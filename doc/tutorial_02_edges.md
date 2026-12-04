## Step 2 — Adding edges

A graph has nodes *and* edges. In this step we write the same 3-point graph as the previous tutorial, plus two edges between the points, each carrying a scalar `weight` property. The full source is `Tutorial02Edges`.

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

The graph corresponding to this data looks like this:

```
graph:            (0)   ->   (1)   ->   (2)
x:                 1.         4.         7. 
y:                 2.         5.         8.
weight:                 1.5        2.5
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

With this, you have a proper directed graph 

(And as in step 1: the metadata must be written before any reader opens the container, since readers cache the container attributes at open time.)

### Reading edges back

Node and edge properties are loaded separately, and each is discovered from its own manifest in the metadata:

```java
final GeffProperties nodeProps = PropertyReader.loadProperties( n5, ElementType.NODE );
final GeffProperties edgeProps = PropertyReader.loadProperties( n5, ElementType.EDGE );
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



