## Step 11 — Reading properties: the GeffProperty abstraction

The writing tutorials (steps 1 to 10) stopped at what lands on disk. This step begins the **reading side**, and its central abstraction is the `GeffProperty<T>` interface: it maps **one** node or edge property into an imglib2-like container in memory.

The container is **lazy**: the Zarr arrays of the property (`values`, `missing`, `data`) are opened through n5-imglib2 as `RandomAccessibleInterval`s, and chunks are read and cached only when they are needed, transparently, even for data larger than memory. The intervals are typed, with `T` the imglib2 `Type<T>` corresponding to the Zarr dtype.

The full source is `Tutorial11ReadingProperties`. We read the minimal graph of step 1, but from the reading side, this time.

### Loading a single property, manually

This is not how you typically would open a property, and doing it by hand here is deliberate. A true reader of GEFF files never names array paths itself: it opens the GEFF store as a whole, and loads **all** the properties of an element type in one call (ids included) from the property metadata that the writer recorded. It then hands out the properties by identifier, with the element index shared across all of them. We will visit this idiom, `GeffProperties.loadProperties`, in **step 13**.

Loading manually is still worth doing once: it shows what a property **is**: up to three Zarr arrays, and nothing more. The whole machinery of the true reader is built on top of this call. Note also that the paths must resolve *within* the store we opened, which is why we hardcode them here; the true reader derives them from the store itself.

```java
String identifier = "x";
String valuesPath = "nodes/props/x/values"; // the Zarr array for "values"
String missingPath = null;                  // no "missing" array: the property is not optional
String dataPath = null;                     // no "data" array: the property is fixed-length

GeffProperty< ? > property = PropertyReader.loadProperty( n5, identifier, new ElementIndex(), valuesPath, missingPath, dataPath );
System.out.println( "property = " + property );
// prints:
//   property = GeffProperty<DoubleType>{identifier="x", scalar}
```

So this particular property is scalar `DoubleType`: one `double` value for every node. The `values` array holds the property values, one per node for a scalar property. The first (and only) dimension of the array is the **element dimension**, and each row corresponds to the property value(s) of one node. The `missing` array flags the elements for which the property is missing, and the `data` array holds the payload of var-length properties; both are absent here.

### General information about the property

```java
x.identifier()   // "x"
x.type()         // DoubleType — the imglib2 type matching the Zarr dtype
x.isOptional()   // false — no "missing" array
x.isVarlength()  // false — no "data" array
x.numElements()  // 3
x.numDimensions()// 0
```

`numDimensions()` is the number of dimensions of the value **carried by a single element**: `0` for a scalar (each element holds one number), `1` for a vector, `2` for a matrix, and so on. It is the rank of the value, not of the array. The `values` array always has one more dimension, the element dimension. And for var-length properties the per-element *shape* may differ from element to element (a polygon with 5 vertices or with 12), but the *number* of dimensions never does. (We meet vector and var-length properties in step 12.)

### Iterating over the elements

The `values()` method exposes the property values **for the current element** as a `RandomAccessibleInterval<T>` which basically a slice into the `values` array. The current element is set with `elementIndex().set( i )`, and the content (and possibly shape) of `values()` changes accordingly:

```java
for ( int i = 0; i < x.numElements(); ++i )
{
    x.elementIndex().set( i );
    DoubleType value = x.values().randomAccess().get();
    System.out.println( i + ": value = " + value.get() );
}
// prints:
//   0: value = 1.0
//   1: value = 4.0
//   2: value = 7.0
```

A detail worth knowing: a `RandomAccess` obtained from the slice can be **reused across elements**. It holds the element index *by reference*, so it stays live when `elementIndex()` moves:

```java
RandomAccess< DoubleType > ra = x.values().randomAccess();
for ( int i = 0; i < x.numElements(); ++i )
{
    x.elementIndex().set( i );
    System.out.println( i + ": value = " + ra.get().get() ); // no new RA needed
}
```

The converse is worth knowing as well: a *copy* of the `RandomAccess` shares the element index as well, and therefore cannot be positioned independently on another element.

The slice is also iterable with an ImgLib2 `Cursor`, as any other interval. As for the `RandomAccess`, the cursor is live: the same cursor can be reused across elements, provided it is `reset()` before iterating the next element's value. For a scalar property, the slice is a 0-dimensional interval with a single value. The cursor yields exactly that value for the current element:

```java
Cursor< DoubleType > c = x.values().cursor();
for ( int i = 0; i < x.numElements(); ++i )
{
    x.elementIndex().set( i );
    c.reset();
    while ( c.hasNext() )
    {
        c.fwd();
        System.out.println( i + ": cursor: value = " + c.get().get() );
    }
    // Of course our cursor has only one value to yield here, but the
    // same code works for vector and matrix properties as well, in
    // which case the cursor iterates all components of the current
    // element's value.
}
// prints:
//   0: cursor: value = 1.0
//   1: cursor: value = 4.0
//   2: cursor: value = 7.0
```

For a vector or var-length property, the cursor iterates the components of the current element's value (step 12). Element-wise iteration, however, is done through the `elementIndex` as above or, more idiomatically, through the *Suppliers* (step 12) and the *bind framework* (step 14).

There are convenience shortcuts that avoid going through `values()` and `randomAccess()`: `getAt()` returns the value of the current element, whatever its per-element dimensionality; for a vector property `getAt( p )` returns its `p`-th component, `getAt( p, q )` the `(p, q)` entry of a matrix property, etc.

### An optional property

Let's read the spheres of step 4, in which the `radius` property is **optional**: some nodes have no radius measured, and the write side recorded them as missing. The property's `missing` array flags them:

```java
GeffProperty< DoubleType > radius = PropertyReader.loadProperty( spheresN5, "radius", new ElementIndex(),
        "nodes/props/radius/values", "nodes/props/radius/missing", null );
System.out.println( "radius = " + radius );
// prints:
//   radius = GeffProperty<DoubleType>{identifier="radius", scalar, optional}
//
// Note the "optional": the property has a "missing" array.

for ( int i = 0; i < radius.numElements(); ++i )
{
    radius.elementIndex().set( i );
    System.out.println( i + ": isMissing = " + radius.isMissing() + ", value = "
            + ( radius.isMissing() ? "-" : radius.getAt().get() ) );
}
// prints:
//   0: isMissing = false, value = 0.5
//   1: isMissing = true, value = -
//   2: isMissing = false, value = 0.7
```

**Warning**: reading an optional property without gating on `isMissing()` does **not** fail. It silently returns whatever the `values` array holds for the missing elements. The write side never touches the values of missing elements (their accessor returned null), so what you read is the array default, `0.0` for numeric types. That is unspecified data, and it can pass for a legitimate value:

```java
for ( int i = 0; i < radius.numElements(); ++i )
{
    radius.elementIndex().set( i );
    System.out.println( i + ": ungated getAt() = " + radius.getAt().get() );
}
// prints:
//   0: ungated getAt() = 0.5
//   1: ungated getAt() = 0.0 <- nonsense
//   2: ungated getAt() = 0.7
```

The missing-ness lives only in the `missing` mask, consulted through `isMissing()`. Step 12 introduces Suppliers that combine `values` and `missing`: a missing element then yields an empty `Maybe`, so you cannot mistake it for a value.

### Decorators: changing the property type

There are various decorators to wrap a `GeffProperty`, for example changing its type. Here we turn the `DoubleType` `x` property into a `FloatType` one:

```java
GeffProperty< FloatType > fx = x.convert( FloatType::new );
fx.elementIndex().set( 0 );
System.out.println( "fx = " + fx + ", fx.getAt() = " + fx.getAt().get() );
// prints:
//   fx = GeffProperty<FloatType>{identifier="x", scalar}, fx.getAt() = 1.0
```

When using the annotation-based constructor parameters (step 14), this happens automatically under the hood: given this parameter

```java
@FromProperty("pos") float[] pos
```

the framework sees that the value must come from a vector property with identifier `pos`, and converts it if needed.
