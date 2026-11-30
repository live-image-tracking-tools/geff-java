# Java-GEFF tutorial

This tutorial shows how to **write** graphs with **geff-java**, from the simplest possible example to advanced shapes such as meshes. It is aimed at developers who have their own data model and want to save it as a [GEFF](https://github.com/live-image-tracking-tools/geff) file.

## Step 1 — The minimal graph

A geff file is a Zarr container (a folder) with two things in it:

- **property datasets** under `nodes/props/<identifier>/`, one folder per  property, holding the property values (and, optionally, a `missing` mask  or the var-length `data` layout);
- **metadata**: graph-level settings (`geff_version`, `directed`, axes,  ...) and a *property manifest* (`node_props_metadata`) that tells a reader which properties exist and how they are laid out.

The simplest graph is a set of nodes with an id and a couple of scalar properties. Here is the full program (from
`src/test/java/org/litt/geff/tutorial/Tutorial01MinimalGraph.java`):

```java
public static final void main( final String[] args ) throws IOException, GeffException
{
	final Path path = tutorialDir.resolve( "minimal.zarr" );

	// Delete any previous run's output.
	FileUtils.deleteDirectory( path.toFile() );

	// ------------------------------------------------------------------------
	// Our data: 3 points: id (int), x (double), y (double)
	// ------------------------------------------------------------------------
	final List< Point > points = List.of(
			new Point( 0, 1., 2. ),
			new Point( 1, 4., 5. ),
			new Point( 2, 7., 8. ) );

	// ------------------------------------------------------------------------
	// Write the graph to a Zarr container.
	// ------------------------------------------------------------------------
	/*
	 * We will use a GeffPropertyWriter. It needs to know what to write,
	 * and how to serialize it. First, what to write is defined the
	 * collection of objects, and by the type of graph objects (nodes or
	 * edges).
	 *
	 * How to serialize the objects is defined by a set of accessors.
	 * The accessors are functions that take an object and return a
	 * value. The writer will call the accessors for each object, and
	 * write the returned values as properties.
	 */
	final GeffPropertyWriter< Point > writer = new GeffPropertyWriter<>( points, ElementType.NODE );
	writer.id( Point::id ) // mandatory: the node ids
			.add( "x", Point::x ) // scalar property
			.add( "y", Point::y ); // scalar property

	/*
	 * The writer writes property datasets. Graph-level metadata (geff
	 * version, directed, ...) is written separately — but the writer
	 * knows everything needed for the property manifest, so it can
	 * pre-fill a metadata builder for you: the geff_version (the version
	 * of the GEFF specification this library implements), the graph
	 * directedness (directed by default — our graph is not, so we amend
	 * it), and the property manifest derived from the properties we just
	 * registered, with their effective dtype. This removes the risk of the
	 * manifest silently drifting from the datasets the writer actually
	 * wrote. build() then enforces all cross-field consistency checks.
	 *
	 * We build the metadata before opening the container, so that both
	 * writes happen in a single try-with-resources block below.
	 */
	final GeffMetadata metadata = writer.newMetadataBuilder()
			.directed( false )
			.build();

	/*
	 * Write everything over the same container: the property datasets
	 * first, then the metadata. Note that the metadata is what a reader
	 * uses to discover the properties, so it must be written before any
	 * reader opens the container (readers cache the attributes at open
	 * time).
	 */
	try (N5Writer n5 = IoUtils.createZarrWriter( path.toString() ))
	{
		writer.write( n5 ); // Perform the write of the property datasets.
		metadata.write( n5 ); // Write the geff attribute over the same container.
	}

	// ------------------------------------------------------------------------
	// Read the graph back.
	// ------------------------------------------------------------------------
	try (N5Reader n5 = IoUtils.openZarrReader( path.toString() ))
	{
		final GeffMetadata readMetadata = GeffMetadata.readFromZarr( path.toString() );
		System.out.println( "GEFF version: " + readMetadata.getGeffVersion() );
		System.out.println( "Directed graph? " + readMetadata.isDirected() );

		// Properties are discovered from the metadata we just wrote.
		final GeffProperties props = IoUtils.loadProperties( n5, ElementType.NODE );
		final Set< String > keys = props.properties().keySet();
		System.out.println( "Number of properties (id excluded): " + keys.size() );
		System.out.println( "\nProperties (id excluded):" );
		for ( final String key : keys )
		{
			final GeffProperty< Object > p = props.property( key );
			System.out.println( " - property: " + key );
			System.out.println( "     - identifier: " + p.identifier() );
			// Note that the our double property is read back as DoubleType,
			// the imglib2 type that matches the Zarr dtype:
			System.out.println( "     - type: " + p.type().getClass() );
			// We did not write any "missing" array, so the property is not
			// optional.
			System.out.println( "     - optional? " + p.isOptional() );
			// Scalar properties are fixed-length.
			System.out.println( "     - varlength? " + p.isVarlength() );
			// The number of elements is the number of nodes in the graph.
			System.out.println( "     - numElements: " + p.numElements() );
			// For scalar properties, numDimensions() is 0.
			System.out.println( "     - numDimensions: " + p.numDimensions() );
		}
		System.out.println( "\nThe id property:" );
		final GeffProperty< ? > idProp = props.id();
		System.out.println( "     - identifier: " + idProp.identifier() );
		/*
		 * Since the id of our Point was a long, it is saved as a '<u8'
		 * (uint64) and deserialized as an imglib2 UnsignedLongType.
		 */
		System.out.println( "     - type: " + idProp.type().getClass() );
		System.out.println( "     - optional? " + idProp.isOptional() );
		System.out.println( "     - varlength? " + idProp.isVarlength() );
		System.out.println( "     - numElements: " + idProp.numElements() );
		System.out.println( "     - numDimensions: " + idProp.numDimensions() );

		System.out.println( "\nIterating over all values" );
		// The properties were written as float64: cast once to the
		// imglib2 type that matches the Zarr dtype.
		@SuppressWarnings( "unchecked" )
		final GeffProperty< DoubleType > x = ( GeffProperty< DoubleType > ) props.properties().get( "x" );
		@SuppressWarnings( "unchecked" )
		final GeffProperty< DoubleType > y = ( GeffProperty< DoubleType > ) props.properties().get( "y" );
		for ( int i = 0; i < props.numElements(); i++ )
		{
			/*
			 * The index of the current element is common to all properties.
			 * Setting it will change the content of the the content of the
			 * values returned by getAt() for all properties, so we just
			 * move the index once.
			 */
			props.elementIndex().set( i );
			// Now all prop values are available for the current element.
			System.out.println( " - point "
					+ props.id().getAt().getInteger()
					+ ": x=" + x.getAt().get()
					+ ", y=" + y.getAt().get() );
		}
	}
}
```

with the data model and output location reduced to their bones:

```java
static final Path tutorialDir = Path.of( "samples/tutorial" );

/** The client's data model: just a point with an id and 2 coordinates. */
record Point( long id, double x, double y ) {}
```

Running it prints:

```
GEFF version: 1.3
Directed graph? false
Number of properties (id excluded): 2

Properties (id excluded):
 - property: y
     - identifier: y
     - type: class net.imglib2.type.numeric.real.DoubleType
     - optional? false
     - varlength? false
     - numElements: 3
     - numDimensions: 0
 - property: x
     - identifier: x
     - type: class net.imglib2.type.numeric.real.DoubleType
     - optional? false
     - varlength? false
     - numElements: 3
     - numDimensions: 0

The id property:
     - identifier: id
     - type: class net.imglib2.type.numeric.integer.UnsignedLongType
     - optional? false
     - varlength? false
     - numElements: 3
     - numDimensions: 0

Iterating over all values
 - point 0: x=1.0, y=2.0
 - point 1: x=4.0, y=5.0
 - point 2: x=7.0, y=8.0
```

(Property names are listed in the order the container reports them.)

### The writer

`GeffPropertyWriter<O>` turns *your* objects into geff property datasets. It is built from accessor functions that map one object of your collection to one property value:

- `.id( supplier )` is **mandatory**. GEFF requires every node and edge to  have an id. Well you can understand that we will need to store ids for nodes for properly writing an edge between two nodes identified by their id. In the example the id supplier returns a `long` here; since we did not pass  a dtype string, the writer stores it with the default Zarr dtype for that  imglib2 type, `<u8` (unsigned 64-bit).
- `.add( identifier, supplier )` adds one property. The `identifier` is the   property name in the file; the `supplier` is a function from your object  to the value. Here `x` and `y` are scalar, fixed-length properties, one `double` per point. Omitting the dtype string again picks the default `float64` for a `double`-returning accessor.
- `.write( n5 )` writes everything to the Zarr container (there are overloads to pick a compression and a chunk size; the defaults are uncompressed data and automatic chunking).

> **Why method references?** The writer offers `.add()` for every property
> flavor: scalars of every primitive type, optional values (`Maybe`),
> fixed-length arrays, variable-length arrays, strings, booleans... All
> these overloads differ only in the *return type* of the accessor
> function, and for a bare lambda such as `p -> p.x()` Java defers figuring
> out the return type until an overload is picked. So it sees dozens of
> candidates and reports "reference to add is ambiguous". A **method
> reference** (`Point::x`) or a **lambda with an explicit parameter type**
> (`( Point p ) -> p.x()`) gives the compiler the return type up front, and
> resolves cleanly. If the accessor is not a method of your class, assign
> the lambda to a typed variable first:
>
> ```java
> final ToDoubleFunction< Point > xFn = p -> p.x() * 2;
> ...
>     .add( "x", xFn )
> ```

### The metadata

The writer only writes *property datasets*. The graph-level metadata is a separate, small step — but you don't write the property manifest by hand: `writer.newMetadataBuilder()` returns a `GeffMetadata.Builder` pre-filled with what the writer knows: the `geff_version` (set to `GeffMetadata.SPEC_VERSION`, the version of the specification this library implements), the graph directedness (`true` by default; amend with `.directed( false )` as we do here), and **the property manifest derived from the properties you registered**, with their effective dtype.

The manifest matters more than it looks: **it is what a reader uses to discover the properties**. With the manifest built by the writer itself, it cannot drift from the datasets the writer wrote — every registered property is declared, with the right dtype. (Before the builder existed, a geff file whose metadata did not list `x` and `y` was read back with the ids only, silently.)

`build()` then runs all the cross-field consistency checks once — the geff version format, and (once shapes are involved, in later steps) the shape specifications against the manifest and the axes — so the returned `GeffMetadata` is valid by construction. Complete the graph-level settings on the builder before calling it: axes, units, property names and descriptions.

Then write everything over the same container in one block: `writer.write( n5 )` for the property datasets, then `metadata.write( n5 )` for the `geff` attribute — the metadata counterpart of the writer's `write`, taking the same already-open `N5Writer`. (The one-shot `GeffMetadata.writeToZarr( metadata, path )` convenience, which opens and closes its own container, still exists.)

> **Order matters.** The Zarr reader caches the container attributes when
> it is opened. Write the metadata *before* you open the reader you will
> use to load the properties back — in the flow above, that happens
> naturally, since `metadata.write( n5 )` precedes the reader — or the
> reader will see the container as it was before the metadata was written.

### Reading back

Reading is three steps:

1. `GeffMetadata.readFromZarr( path )` reads the metadata (a fresh reader  is opened internally).
2. `IoUtils.loadProperties( n5, ElementType.NODE )` loads the properties    *listed in the metadata* as a `GeffProperties` collection: the mandatory `id` plus one `GeffProperty` per declared property. Properties are imglib2-backed and lazy: only the chunks a property actually touches are read, so files larger than memory work out of the box.
3. Access the values through a **shared element index**:   `props.elementIndex().set( i )` positions *all* the properties of the collection at once; `prop.getAt()` then returns the value of that one property for element `i`.

The concrete imglib2 type of a property is fixed by the Zarr dtype in the file, which is only known at runtime: the `double` properties come back as `DoubleType`, and the `long` id (stored as `<u8`) comes back as `UnsignedLongType`. The `GeffProperty<T>` generic parameter carries no runtime check, so cast once when you fetch a property and keep it typed afterwards:

```java
@SuppressWarnings( "unchecked" )
final GeffProperty< DoubleType > x = ( GeffProperty< DoubleType > ) props.properties().get( "x" );
```

For the id, the spec only requires it to be an integer; use the `IntegerType` accessors (`getInteger()`, `getLong()`, ...) and you never need to know the concrete type:

```java
props.elementIndex().set( i );
final long id = props.id().getAt().getInteger();
```

---

## Step 2 — Adding edges

A graph has nodes *and* edges. In this step we write the same 3-point graph as step 1, plus two edges between the points, each carrying a scalar `weight` property. The full source is `Tutorial02Edges`.

```java
import java.util.List;
import java.util.function.Supplier;

import org.litt.geff.GeffMetadata;
import org.litt.geff.io.GeffPropertyWriter;
import org.litt.geff.io.IoUtils;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.GeffProperty;
import org.litt.geff.props.Suppliers;

record Point( long id, double x, double y )
{}

record Edge( long source, long target, double weight )
{}
```

The edges are identified by the **source and target node ids**, not by their position in the list. The graph is directed (the GEFF default), so the order matters: an edge `[1, 2]` is not the same as `[2, 1]`.

```java
final List< Point > points = List.of(
        new Point( 0, 1., 2. ),
        new Point( 1, 4., 5. ),
        new Point( 2, 7., 8. ) ); 
// Their order does not matter for edges; only their ids.

final List< Edge > edges = List.of(
        new Edge( 0, 1, 1.5 ), // edge from node 0 to node 1, weight 1.5
        new Edge( 1, 2, 2.5 ) );
```

### The edge writer

Edges get their own `GeffPropertyWriter`, with the `EDGE` element type. The properties register exactly as before: `weight` is a scalar `double` property, one value per edge:

```java
final GeffPropertyWriter< Point > nodeWriter = new GeffPropertyWriter<>( points, ElementType.NODE );
nodeWriter.id( Point::id ) // mandatory: the node ids
        .add( "x", Point::x )
        .add( "y", Point::y );

final GeffPropertyWriter< Edge > edgeWriter = new GeffPropertyWriter<>( edges, ElementType.EDGE );
edgeWriter.id( Edge::source, Edge::target ) // the [source, target] pair
        .add( "weight", Edge::weight ); // a scalar property on edges
```

The one difference is the **id**. The id of an edge is not a single number: it is the pair `[source, target]` of node ids. The two-accessor form `id( Edge::source, Edge::target )` states this directly. The pair travels in the file as a fixed-length vector of 2 unsigned integers per edge, and as with the other id overloads, method references or explicitly typed lambdas are needed to pick the overload (see the note in step 1).

### One metadata for the whole graph

Each writer knows the manifest of the properties *it* writes, but the graph-level metadata is one object holding **both** manifests: 

- node properties in `node_props_metadata`, 
- edge properties in `edge_props_metadata`. 

To compose several writers onto a single builder, use `fillFrom( writer )`: it fills the manifest matching the writer's element type and leaves the graph-level settings (`geff_version`, directedness, axes, ...) untouched, so the calls can be chained in any order:

```java
final GeffMetadata metadata = GeffMetadata.builder()
        .fillFrom( nodeWriter ) // node manifest (x, y)
        .fillFrom( edgeWriter ) // edge manifest (weight)
        .build();
```

The builder defaults to the current GEFF version and to a **directed** graph, which is what our example is; call `.directed( false )` to amend it for an undirected graph. As in step 1, `build()` enforces all the cross-field checks once, and the whole graph goes over the same container in one try-with-resources block:

```java
try (N5Writer n5 = IoUtils.createZarrWriter( path.toString() ))
{
    nodeWriter.write( n5 ); // Write the node property datasets.
    edgeWriter.write( n5 ); // Write the edge property datasets.
    metadata.write( n5 ); // Write the geff attribute over the same container.
}
```

(And as in step 1: the metadata must be written before any reader opens the container, since readers cache the container attributes at open time.)

### Reading edges back

Node and edge properties are loaded separately, and each is discovered from its own manifest in the metadata:

```java
final GeffProperties nodeProps = IoUtils.loadProperties( n5, ElementType.NODE );
final GeffProperties edgeProps = IoUtils.loadProperties( n5, ElementType.EDGE );
```

Within `edgeProps`, the element index works exactly as for nodes: it is common to the id property and all the edge properties. The id of an edge is a fixed-length vector of 2 values, so it is read through an *array* supplier:

```java
@SuppressWarnings( "unchecked" )
final GeffProperty< DoubleType > weight = ( GeffProperty< DoubleType > ) edgeProps.properties().get( "weight" );
final Supplier< long[] > edgeId = Suppliers.asLongArraySupplier( edgeProps.id() );

for ( int i = 0; i < edgeProps.numElements(); i++ )
{
    edgeProps.elementIndex().set( i );
    final long[] ids = edgeId.get();
    System.out.println( " - edge " + ids[ 0 ] + " -> " + ids[ 1 ] + ": weight=" + weight.getAt().get() );
}
```

Running the tutorial prints:

```
GEFF version: 1.3
Directed graph? true
Node properties (id excluded): [x, y]
Edge properties (id excluded): [weight]

Iterating over the edges:
 - edge 0 -> 1: weight=1.5
 - edge 1 -> 2: weight=2.5
```

The file this step produces contains the `nodes` group of step 1 plus an `edges` group with the same layout: `edges/ids` (2 columns, `uint64`) and `edges/props/weight/values` (`float64`). 
The corresponding file looks like this:
```sh
❯ tree samples/tutorial/edges.zarr
samples/tutorial/edges.zarr
├── edges
│   ├── ids
│   │   ├── c
│   │   │   └── 0
│   │   │       └── 0
│   │   └── zarr.json
│   ├── props
│   │   ├── weight
│   │   │   ├── values
│   │   │   │   ├── c
│   │   │   │   │   └── 0
│   │   │   │   └── zarr.json
│   │   │   └── zarr.json
│   │   └── zarr.json
│   └── zarr.json
├── nodes
│   ├── ids
│   │   ├── c
│   │   │   └── 0
│   │   └── zarr.json
│   ├── props
│   │   ├── x
│   │   │   ├── values
│   │   │   │   ├── c
│   │   │   │   │   └── 0
│   │   │   │   └── zarr.json
│   │   │   └── zarr.json
│   │   ├── y
│   │   │   ├── values
│   │   │   │   ├── c
│   │   │   │   │   └── 0
│   │   │   │   └── zarr.json
│   │   │   └── zarr.json
│   │   └── zarr.json
│   └── zarr.json
└── zarr.json
```

And the metadata stored in the `zarr.json` file looks like this:

`❯ cat samples/tutorial/edges.zarr/zarr.json`

```json
{
  "zarr_format": 3,
  "node_type": "group",
  "attributes": {
    "geff": {
      "geff_version": "1.3",
      "directed": true,
      "node_props_metadata": {
        "x": {
          "identifier": "x",
          "dtype": "float64",
          "varlength": false
        },
        "y": {
          "identifier": "y",
          "dtype": "float64",
          "varlength": false
        }
      },
      "edge_props_metadata": {
        "weight": {
          "identifier": "weight",
          "dtype": "float64",
          "varlength": false
        }
      }
    }
  }
}
```

