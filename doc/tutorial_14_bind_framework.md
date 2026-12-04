## Step 14 — The bind framework

Steps 11 to 13 read properties, but the client code still iterates elements and feeds values by hand. The bind framework does it for you: you describe your element type with a **builder**, an object with one method annotated `@NodeConstructor` (or `@EdgeConstructor` for edges), whose parameters are annotated with `@FromId` and `@FromProperty`. Binding the builder to a `GeffProperties` collection yields an element factory that invokes the method once per element, feeding each parameter from the matching property, with automatic type conversion where needed.

The full source is `Tutorial14BindFramework`. We read the spheres of step 4, the fork of step 10, and the labels of step 12.

### The simple case

```java
public static class CellBuilder
{
    record Cell( long id, double x, double y, double z, double radius ) {}

    List< Cell > cells = new ArrayList<>();

    @NodeConstructor
    public void addNode(
            @FromId long id,
            @FromProperty( "x" ) double x,
            @FromProperty( "y" ) double y,
            @FromProperty( "z" ) double z,
            @FromProperty( "radius" ) MaybeDouble radius )
    {
        System.out.println( id + ": x = " + x + ", y = " + y + ", z = " + z + ", radius = "
                + ( radius.isPresent() ? radius.get() : "MISSING" ) );
        // buildElements returns nothing: the builder is the collector.
        // We accumulate the built cell, and retrieve the list below.
        double r = radius.isPresent() ? radius.get() : Double.NaN;
        cells.add( new Cell( id, x, y, z, r ) );
    }
}

GeffProperties nodeProps = PropertyReader.loadProperties( n5, ElementType.NODE );
CellBuilder builder = new CellBuilder();
buildElements( builder, nodeProps );
// prints:
//   0: x = 1.0, y = 2.0, z = 3.0, radius = 0.5
//   1: x = 4.0, y = 5.0, z = 6.0, radius = MISSING
//   2: x = 7.0, y = 8.0, z = 9.0, radius = 0.7

System.out.println( "built " + builder.cells.size() + " cells; first: " + builder.cells.get( 0 ) );
// prints:
//   built 3 cells; first: Cell[id=0, x=1.0, y=2.0, z=3.0, radius=0.5]
//
// (The missing radius was stored as NaN in this example. A real
// application would keep the MaybeDouble, or use OptionalDouble.)
```

One call builds every element. `buildElements` returns nothing: **the builder is the collector**. It is free to accumulate the elements however it wants, so the framework cannot guess what to return; you retrieve what it built from the builder afterwards. The optional `radius` is declared as a `MaybeDouble`; `OptionalDouble` would work the same. Note that the builder classes are **public**: the framework binds them with method handles, which cannot reach into package-private classes.

### Mixing bound and manual parameters

You can mix and match: the builder takes a plain supplier built by hand (step 12) in its constructor, and annotated parameters for the rest. The manual supplier closes over the **shared** element index of the collection, which the framework advances for every element, so it reads the right element:

```java
public static class MixedBuilder
{
    private Supplier< OptionalDouble > radiusSupplier;

    MixedBuilder( GeffProperties nodeProps )
    {
        radiusSupplier = Suppliers.asOptionalDoubleSupplier( nodeProps.property( "radius" ) );
    }

    @NodeConstructor
    public void addNode(
            @FromId long id,
            @FromProperty( "x" ) double x )
    {
        System.out.println( id + ": x = " + x + ", manual radius = " + radiusSupplier.get() );
    }
}
// prints:
//   0: x = 1.0, manual radius = OptionalDouble[0.5]
//   1: x = 4.0, manual radius = OptionalDouble.empty
//   2: x = 7.0, manual radius = OptionalDouble[0.7]
```

### Driving the loop yourself: ElementCreator

`buildElements` is a convenience: it binds the builder and loops over all elements. The binding itself is available as an `ElementCreator`, with a `createElement( i )` method that sets the element index and invokes the constructor method. This lets you drive the iteration: skip elements, interleave your own code, etc.

```java
ElementCreator creator = ElementCreator.of( new CellBuilder(), nodeProps );
for ( int i = 0; i < nodeProps.numElements(); ++i )
{
    nodeProps.elementIndex().set( i );
    if ( nodeProps.property( "radius" ).isMissing() )
        continue; // skip this element
    creator.createElement( i );
}
// prints:
//   0: x = 1.0, y = 2.0, z = 3.0, radius = 0.5
//   2: x = 7.0, y = 8.0, z = 9.0, radius = 0.7
```

### Automatic type conversion

The fork of step 10 declares `t` and `tracklet_id` as `uint32` on disk, and the id as `uint64`. The builder declares them as `int`, `long` and `long`: the framework sees the mismatch and converts automatically. And since the builder accumulates into a list, this is real construction: an object graph built from a geff file:

```java
public static class TimestepBuilder
{
    record Cell( long id, int t, long trackletId ) {}

    List< Cell > cells = new ArrayList<>();

    @NodeConstructor
    public void addNode(
            @FromId long id,
            @FromProperty( "t" ) int t,
            @FromProperty( "tracklet_id" ) long trackletId )
    {
        cells.add( new Cell( id, t, trackletId ) );
    }
}

GeffProperties coreProps = PropertyReader.loadProperties( n5, ElementType.NODE, "core.geff" );
TimestepBuilder builder = new TimestepBuilder();
buildElements( builder, coreProps );
System.out.println( "built " + builder.cells.size() + " cells; first: " + builder.cells.get( 0 )
        + ", last: " + builder.cells.get( builder.cells.size() - 1 ) );
// prints:
//   built 17 cells; first: Cell[id=0, t=0, trackletId=1], last: Cell[id=16, t=6, trackletId=4]
```

### Strings

The labels of step 12 are string properties (the spec-compliant Zarr `string` datasets). Declaring the parameter as `String` makes the framework bind through the string supplier, exactly like the `asMaybeStringSupplier` flavor of step 12:

```java
public static class LabelBuilder
{
    List< String > labels = new ArrayList<>();

    @NodeConstructor
    public void addNode(
            @FromId long id,
            @FromProperty( "label" ) String label )
    {
        labels.add( label );
    }
}
// prints:
//   labels: [apical, basal, side]
```

### Binding errors

Binding happens when the builder is bound to the collection, that is, when `buildElements` or `ElementCreator.of` is called, not when elements are created. A builder asking for a property the store does not have fails right away, with a clear message:

```java
try
{
    buildElements( new BadBuilder(), nodeProps );
}
catch ( Throwable e )
{
    System.out.println( e.getClass().getSimpleName() + ": " + e.getMessage() );
}
// prints:
//   NoSuchElementException: No property "height" found
```

(Today the error surfaces as a `NoSuchElementException`; it may be wrapped in a `GeffBindError` in a future version.)
