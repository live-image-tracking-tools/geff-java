## Step 13 — Loading all the properties: the GeffProperties collection

Steps 11 and 12 loaded properties manually, naming the Zarr arrays. This is the honest way to see what a property *is*, but not how a reader works. A true reader of GEFF files opens the store as a whole and loads **all** the properties of an element type in one call: the ids included, the paths derived from the property metadata the writer recorded, and the element index shared across everything. The result is a `GeffProperties` collection: the counterpart of the writer of the earlier steps.

The full source is `Tutorial13LoadingProperties`. We read the spheres of step 4, which carry `x`, `y`, `z` and an optional `radius`, then a nested geff group (step 10), and finally we see how to inject hand-loaded properties into a collection.

### Loading all the node properties at once

One call. No array paths: `loadProperties` reads the property metadata from the geff group of the store, determines for each property whether it is optional and/or var-length, derives the canonical Zarr array paths, and loads one `GeffProperty` per property, the `id` property included:

```java
GeffProperties nodeProps = PropertyReader.loadProperties( n5, ElementType.NODE );
System.out.println( "nodeProps = " + nodeProps );
// prints:
//   nodeProps = GeffProperties{
//     elementType=NODE,
//     numElements=3,
//     elementIndex=0,
//     id=GeffProperty<UnsignedLongType>{identifier="id", scalar},
//     properties={
//       x=GeffProperty<DoubleType>{identifier="x", scalar}
//       y=GeffProperty<DoubleType>{identifier="y", scalar}
//       z=GeffProperty<DoubleType>{identifier="z", scalar}
//       radius=GeffProperty<DoubleType>{identifier="radius", scalar, optional}}
//     }
```

The collection mirrors what the `GeffPropertyWriter` built in the earlier steps: an id, the properties by identifier, the number of elements, and one element index shared by everything.

### Retrieving properties by identifier

```java
GeffProperty< DoubleType > x = nodeProps.property( "x" );
GeffProperty< DoubleType > radius = nodeProps.property( "radius" );
// nodeProps.property("x") = GeffProperty<DoubleType>{identifier="x", scalar}
// nodeProps.property("radius") = GeffProperty<DoubleType>{identifier="radius", scalar, optional}
```

The optional flag was derived from the presence of the `missing` array on disk. Everything we learned in steps 11 and 12 applies to these properties: cursors, `getAt()`, suppliers, converters, decorators.

### The shared element index: everything moves in lock-step

All the properties of the collection share **one** `ElementIndex`. Setting it on the collection, or on any single property, which is the same object, positions *every* property on the same element. This is what makes multi-property iteration painless:

```java
nodeProps.elementIndex().set( 1 );
x.elementIndex().get()      // 1
radius.elementIndex().get() // 1
```

### Iterating all the elements, all the properties

The payoff: with the shared element index and the suppliers of step 12, iterating a graph's properties is a plain loop. The optional `radius` goes through its `OptionalDouble` supplier, so the missing element cannot be mistaken for a value (the warning of step 11):

```java
DoubleSupplier sx = Suppliers.asDoubleSupplier( x );
DoubleSupplier sy = Suppliers.asDoubleSupplier( y );
DoubleSupplier sz = Suppliers.asDoubleSupplier( z );
Supplier< OptionalDouble > sradius = Suppliers.asOptionalDoubleSupplier( radius );
for ( int i = 0; i < nodeProps.numElements(); ++i )
{
    nodeProps.elementIndex().set( i );
    System.out.println( i + ": x = " + sx.getAsDouble()
            + ", y = " + sy.getAsDouble()
            + ", z = " + sz.getAsDouble()
            + ", radius = " + ( sradius.get().isPresent() ? sradius.get().getAsDouble() : "MISSING" ) );
}
// prints:
//   0: x = 1.0, y = 2.0, z = 3.0, radius = 0.5
//   1: x = 4.0, y = 5.0, z = 6.0, radius = MISSING
//   2: x = 7.0, y = 8.0, z = 9.0, radius = 0.7
```

### The `put()` escape hatch

Sometimes you have a `GeffProperty` that did **not** come from the reader: loaded manually from a non-standard location (e.g. an old geff file whose property metadata is missing), or built in memory by hand. `put()` inserts it into the collection, after which it is indistinguishable from the loaded ones:

```java
GeffProperty< ? > x2 = PropertyReader.loadProperty( n5, "x2", nodeProps.elementIndex(),
        "nodes/props/x/values", null, null );
nodeProps.put( x2 );
System.out.println( nodeProps.properties().keySet() );
// prints: [x, y, z, radius, x2]
```

Note the element index given to `loadProperty`: the **shared** one of the collection. The injected property then moves in lock-step with everything else. This is precisely what makes it usable by the suppliers and the bind framework of step 14.

This is how the reader supports geff files that predate property metadata, or exotic layouts: the caller names the arrays, the collection does the rest.

### Nested geff groups: the `geffGroup` flavor, driven by the related objects

The geffception store of step 10 keeps its graphs in **nested** groups: `core.geff`, then `tracklet.geff` inside it, then `lineage.geff` inside that. The container root is *not* itself a geff: `loadProperties` takes the geff group as an argument, relative to the container root, to point the reader at the graph to load.

But how does a true reader know **which** group to open? For the primary graph, by convention (or the caller decides). For the nested ones, the store tells it: each geff group's metadata carries related objects of type `geff` (step 9), whose `path` points at the nested graph. `resolve()` turns that relative path into the group path `loadProperties` expects. So we never guess: we load a graph, ask its metadata where its nested graphs are, and descend.

```java
// The primary graph: the cell graph of the fork (step 10).
GeffProperties coreProps = PropertyReader.loadProperties( n5, ElementType.NODE, "core.geff" );
System.out.println( "core.geff: numElements = " + coreProps.numElements()
        + ", properties = " + coreProps.properties().keySet() );
// prints:
//   core.geff: numElements = 17, properties = [x, y, t, tracklet_id]

// The store tells us where the tracklet graph lives: the geff related
// object of the core metadata, resolved against the group we are in.
GeffMetadata coreMeta = GeffMetadata.readFromN5( n5, "core.geff" );
RelatedObject trackletRo = coreMeta.getRelatedObjects().getGeffObjects().get( 0 );
String trackletGroup = trackletRo.resolve( "core.geff" );
// prints: tracklet graph at: core.geff/tracklet.geff

GeffProperties trackletProps = PropertyReader.loadProperties( n5, ElementType.NODE, trackletGroup );
// prints: tracklet.geff: numElements = 4, properties = [lineage_id, n_nodes]

// And once more, down to the lineage graph.
GeffMetadata trackletMeta = GeffMetadata.readFromN5( n5, trackletGroup );
RelatedObject lineageRo = trackletMeta.getRelatedObjects().getGeffObjects().get( 0 );
String lineageGroup = lineageRo.resolve( trackletGroup );
// prints: lineage graph at: core.geff/tracklet.geff/lineage.geff

GeffProperties lineageProps = PropertyReader.loadProperties( n5, ElementType.NODE, lineageGroup );
// prints: lineage.geff: numElements = 2, properties = [n_tracklets]
```

We open `core.geff` first because it is the top of the chain; every group after it, we don't guess: the store tells us.
