## Step 9 — Related objects: linking the graph to its segmentation

A graph of detections is rarely alone: it usually belongs to a dataset that also holds the raw image and the segmentation it was computed on. The masks themselves are too bulky to live in the graph. The GEFF specification does not define a mask shape but it defines how to point at them:

- the special **`seg_id`** node property stores the label of each node in a label image. It is an optional property like any other: if it is absent, the graph is simply not associated with a segmentation;
- the **`related_objects`** metadata declares where the label image is, and which property holds the labels.

The full source is `Tutorial09RelatedObjects`. We will write 4 detections over 2 frames, each with the label of the object it belongs to.

```java
// A detection in a 2D time-lapse, with the label it belongs to in the
// segmentation. Label values are not unique across time: two detections
// of different frames can carry the same label, for they belong to
// different objects of the segmentation (one per frame).
record Cell( long id, double x, double y, int t, int segId )
{}

List< Cell > cells = List.of(
        new Cell( 0, 10.5, 20.5, 0, 1 ),
        new Cell( 1, 40.0, 21.0, 0, 2 ),
        new Cell( 2, 11.0, 20.8, 1, 1 ),
        new Cell( 3, 41.0, 21.5, 1, 3 ) );
```

Note the repeated labels: the object 1 of frame 0 and the object 1 of frame 1 are different objects, both labeled 1 in their frame of the segmentation. The specification states that **`seg_id` values do not need to be unique across time**. The time `t` is the frame index, declared with the axis unit `frame` (see the "frame index or physical time?" note of step 6): for linking to a segmentation, frames are what the label image is organized by.

### Declaring the related objects

The `seg_id` property itself is registered as any scalar property of step 1. The link is declared in the metadata, with the `relatedObjects` call of the builder:

```java
final GeffMetadata metadata = writer.newMetadataBuilder()
        .axes( ... ) // as in step 6
        .relatedObjects( new RelatedObjects()
                .image( "../raw/" )
                .labels( "../segmentation/", "seg_id" ) )
        .build();
```

`RelatedObjects` is a small collection with one factory per object kind:

- `.image( path )`: the raw image the tracking was computed on;
- `.labels( path, nodeProp )` : a label image: `path` points to it, and `nodeProp` names the node property whose value is the label in that image (here, the literal `seg_id` of the specification);
- `.geff( path )` : a nested geff file — GEFFception, the subject of step 10; the 2-argument overload `.geff( path, nodeProp )` also names the property that maps this graph's nodes to the nested graph's node ids;

These collection factories delegate to the static factories of `RelatedObject` itself — `RelatedObject.labels( path, nodeProp )`, `RelatedObject.image( path )` and the two `RelatedObject.geff( ... )` overloads — which build a single entry when you assemble the collection another way.

The paths are stored verbatim, and are **relative to the geff group**, the folder that holds the graph. The specification's canonical layout puts everything under a shared top-level zarr group, with the related objects as siblings of the geff group:

```
experiment.zarr/
├── tracking_graph.geff/     ← the geff group (the graph + its metadata)
│   ├── nodes/
│   └── edges/
├── segmentation/            ← the label image ("# optional:" per the spec)
└── raw/                     ← the raw image
```

From inside `tracking_graph.geff/`, the path `../segmentation/` is exactly the label image that sits next to the graph: the two dots climb out of the geff group, into the top-level zarr group. The specification shows this layout in its example but does not spell the rule out; the convention is that all related objects are siblings of the geff group within the top-level zarr group. Java-GEFF encodes it in `RelatedObject.resolve( geffGroup )`, which turns the declared path into a group path ready for the readers.

In this tutorial we write the geff group at the container root. So the geff group *is* the container, and `../segmentation/` points at the folder next to `related-objects.zarr` in `samples/tutorial/` — `resolve()` keeps the leading `..`, for the target lies outside the container. Writing the label image, and joining the result with the container location, is the consumer's job: Java-GEFF stores and reads the declaration, nothing more.

### What lands on disk

```json
{
  "geff_version": "1.3",
  "directed": true,
  "related_objects": [
    { "type": "image", "path": "../raw/", "node_prop": null },
    { "type": "labels", "path": "../segmentation/", "node_prop": "seg_id" }
  ]
}
```

Related objects are validated with the rest of the metadata on every write and read: a missing type or path, or a `node_prop` on an image object, fails before anything lands on disk.

### Reading back

The related objects come back with the metadata, sorted by kind:

```java
final GeffMetadata readMetadata = GeffMetadata.readFromZarr( path.toString() );
System.out.println( "Related objects:" );
for ( final RelatedObject ro : readMetadata.getRelatedObjects().getObjects() )
{
    System.out.println( " - type: " + ro.getType() + ", path: " + ro.getPath()
            + ", node prop: " + ro.getNodeProp() );
}

// The declared paths are relative to the geff group. Here the geff group
// is the container root, so resolve() keeps the leading "..": the label
// image and the raw image sit NEXT TO the container, in samples/tutorial/
// — a geff group nested inside a shared top-level zarr group would
// resolve them to siblings inside it (see step 10).
final RelatedObject labelsRo = readMetadata.getRelatedObjects().getLabels().get( 0 );
System.out.println( "The segmentation resolves to: " + labelsRo.resolve( null ) );
```

And the `seg_id` property is read as any other property, now carrying its meaning:

```java
final GeffProperties nodeProps = PropertyReader.loadProperties( n5, ElementType.NODE );
// ... x, y, t fetched as in step 6 ...
final GeffProperty< UnsignedIntType > segIdProp =
        ( GeffProperty< UnsignedIntType > ) nodeProps.properties().get( "seg_id" );

for ( int i = 0; i < nodeProps.numElements(); i++ )
{
    nodeProps.elementIndex().set( i );
    System.out.println( " - cell " + nodeProps.id().getAt().getInteger()
            + ": x=" + xProp.getAt().get()
            + ", y=" + yProp.getAt().get()
            + ", t=" + tProp.getAt().get()
            + " -> label " + segIdProp.getAt().get() );
}
```

Running it prints:

```
Related objects:
 - type: image, path: ../raw/, node prop: null
 - type: labels, path: ../segmentation/, node prop: seg_id
The segmentation resolves to: ../segmentation

Iterating over the detections:
 - cell 0: x=10.5, y=20.5, t=0 -> label 1
 - cell 1: x=40.0, y=21.0, t=0 -> label 2
 - cell 2: x=11.0, y=20.8, t=1 -> label 1
 - cell 3: x=41.0, y=21.5, t=1 -> label 3
```

To resolve a node to its mask: read the label image at `../segmentation/`, and take the object of label `seg_id(i)` in the frame of time `t(i)` . The labels are scoped per time point.
