## Step 10 — GEFFception: tracking graphs, tracklets and lineages

Some properties are computed for an entire tracklet or lineage rather than for an individual node: the average displacement of a track, the number of cells in a lineage. Duplicating them on every node is wasteful and error-prone. The GEFF specification supports **GEFFception**: hierarchical nesting of geff files, where a geff group contains another complete geff group whose node ids are the values of a node property of the outer graph.

The tracking conventions of the specification ([docs/tracking](https://liveimagetrackingtools.org/geff/main/tracking/)) build on this and define the full-depth structure this tutorial writes:

- the **tracking graph** (`core.geff`): the detections and the edges that connect them. A node's `tracklet_id` property states which tracklet it belongs to;
- the **tracklet graph** (`tracklet.geff`): one node per tracklet, whose node ids *are* the tracklet ids of the core graph. Its edges mirror the divisions; its nodes carry the lineage they belong to;
- the **lineage graph** (`lineage.geff`): one node per lineage, whose node ids *are* the lineage ids of the tracklet graph. No edges: a lineage is a *weakly connected component* of the graph, whereas a tracklet is a *simple path*:  the initiating node may have any incoming degree (except 1), the terminating node any outgoing degree (except 1), and the interior nodes exactly 1 in and 1 out.

The full source is `Tutorial10Geffception`. We write a fork over 7 frames: one cell that divides in 2 daughter cells at frame 4, plus a second track with no divisions.

### The model

```java
// A detection in a 2D time-lapse, with the tracklet it belongs to. The
// tracklet id is what links the core graph to the tracklet graph.
record Cell( long id, double x, double y, int t, int trackletId )
{}

// A tracklet node of the nested tracklet graph: its id IS the tracklet id
// of the core graph. It carries the lineage it belongs to, and a property
// of the tracklet itself.
record Tracklet( long trackletId, int lineageId, int nNodes )
{}

// A lineage node of the nested lineage graph: its id IS the lineage id of
// the tracklet graph. It carries a property of the lineage itself.
record Lineage( long lineageId, int nTracklets )
{}

// A graph edge: source and target node ids.
record Link( long source, long target )
```

The core graph has 17 nodes over 7 frames: the parent tracklet (frames 0–3), two daughter tracklets (frames 4–6) and a lone track running over all 7 frames. The division is written with the edges: the parent's last node has **two outgoing edges**, one per daughter. The terminating node of a tracklet may have any outgoing degree, which is exactly how the specification defines the end of a tracklet. The tracklet graph has 4 nodes and 2 edges (parent → daughters); the lineage graph has 2 nodes and none.

The fork, drawn over its 7 frames (the fork line carries two tracklets: tracklet 1 up to the division, then tracklet 2 carries on):

```
frames:      0    1    2    3    4    5    6

tracklet 1   0─── 1─── 2─── 3─┬─ 4─── 5─── 6   ← tracklet 2 (daughter 1)
tracklet 3                    └─ 7─── 8─── 9   ← daughter 2
tracklet 4  10───11───12───13───14───15───16   ← the lone track
```

Tracklets 2 and 3 make up the two branches of the fork, and together with their parent (tracklet 1) they form lineage 1; the lone track is lineage 2, with no divisions.

### Three geff groups, nested

The layout follows the example of the tracking docs:

```
geffception.zarr/
└── core.geff/               ← the detections and their edges
    ├── nodes/
    ├── edges/
    └── tracklet.geff/       ← one node per tracklet
        ├── nodes/
        ├── edges/
        └── lineage.geff/    ← one node per lineage
            ├── nodes/
            └── edges/
```

Each group is written with its own writers and metadata; the `geffGroup` argument of the writer places the geff hierarchy under a group of the container, and the metadata is written to the same group with `writeToN5`:

```java
GeffMetadata coreMetadata = GeffMetadata.builder()
        .fillFrom( nodeWriter )
        .fillFrom( edgeWriter )
        .axes( ... ) // as in step 6
        // The track conventions of the specification: track_node_props
        // declares which node property carries the tracklet membership.
        .trackNodeProps( Map.of( "tracklet", "tracklet_id" ) )
        // The geffception link: the related object points at the nested
        // tracklet graph, and its node_prop is the property whose values
        // are the node ids of that graph.
        .relatedObjects( new RelatedObjects().geff( "tracklet.geff", "tracklet_id" ) )
        .build();
```

The `node_prop` semantics: it names a node property of the **outer** graph whose values are the node ids of the **inner** graph. Node *i* of the core graph (a detection, `tracklet_id = 1`) maps to node 1 of the tracklet graph (the tracklet), which carries its own properties. Note the path: the nested graph lives **inside** the geff group, so the path is bare, `tracklet.geff`, without the `../` of the sibling objects of step 9. As in step 9, the `RelatedObjects` collection factory delegates to `RelatedObject.geff( path, nodeProp )`, which builds the single entry when you assemble the collection another way.

The tracklet graph repeats the trick one level down, linking to the lineage graph through `lineage_id`:

```java
GeffMetadata trackletMetadata = GeffMetadata.builder()
        .fillFrom( trackletNodeWriter )
        .fillFrom( trackletEdgeWriter )
        .trackNodeProps( Map.of( "lineage", "lineage_id" ) )
        .relatedObjects( new RelatedObjects().geff( "lineage.geff", "lineage_id" ) )
        .build();
```

Notice the elegance of the inner writers: the id of a tracklet node *is* its tracklet id, so `.id( Tracklet::trackletId )` writes node ids that the outer graph's property values point at.

The lineage graph has no edges, but every geff group must contain **both** a nodes group and an edges group (albeit empty), per the specification. So an empty edge set is written all the same, with a writer over an empty list:

```java
GeffPropertyWriter< Link > lineageEdgeWriter = new GeffPropertyWriter<>( List.of(), ElementType.EDGE );
lineageEdgeWriter.id( Link::source, Link::target );
```

Writing is three groups, outermost first:

```java
try (N5Writer n5 = IoUtils.createZarrWriter( path.toString() ))
{
    nodeWriter.write( n5, null, 0, "core.geff" );
    edgeWriter.write( n5, null, 0, "core.geff" );
    coreMetadata.writeToN5( n5, "core.geff" );
    trackletNodeWriter.write( n5, null, 0, "core.geff/tracklet.geff" );
    trackletEdgeWriter.write( n5, null, 0, "core.geff/tracklet.geff" );
    trackletMetadata.writeToN5( n5, "core.geff/tracklet.geff" );
    lineageNodeWriter.write( n5, null, 0, "core.geff/tracklet.geff/lineage.geff" );
    lineageEdgeWriter.write( n5, null, 0, "core.geff/tracklet.geff/lineage.geff" );
    lineageMetadata.writeToN5( n5, "core.geff/tracklet.geff/lineage.geff" );
}
```

### What lands on disk

The core metadata carries both the track conventions and the geffception link:

```json
{
  "geff_version": "1.3",
  "directed": true,
  "track_node_props": { "tracklet": "tracklet_id" },
  "related_objects": [
    { "type": "geff", "path": "tracklet.geff", "node_prop": "tracklet_id" }
  ]
}
```

and the tracklet metadata, one level down, mirrors it:

```json
{
  "geff_version": "1.3",
  "directed": true,
  "track_node_props": { "lineage": "lineage_id" },
  "related_objects": [
    { "type": "geff", "path": "lineage.geff", "node_prop": "lineage_id" }
  ]
}
```

### Reading back, following the chain

The related objects of type `geff` are found with `getGeffObjects()`. The path of a related object is relative to the geff group: from `core.geff`, the path `tracklet.geff` resolves to `core.geff/tracklet.geff`. The chain is followed with `RelatedObject.resolve( geffGroup )`, which turns the declared path into a group path directly usable by the readers — a bare path goes *inside* the geff group, and the two hops of the chain are just two `resolve` calls:

```java
GeffMetadata coreMetadataRead = GeffMetadata.readFromN5( n5, "core.geff" );
RelatedObject coreRo = coreMetadataRead.getRelatedObjects().getGeffObjects().get( 0 );

GeffProperties nodeProps = PropertyReader.loadProperties( n5, ElementType.NODE, "core.geff" );
// ... x, y, t, tracklet_id fetched as in step 9 ...

String trackletGroup = coreRo.resolve( "core.geff" );
GeffMetadata trackletMetadataRead = GeffMetadata.readFromN5( n5, trackletGroup );
GeffProperties trackletProps = PropertyReader.loadProperties( n5, ElementType.NODE, trackletGroup );
// ... lineage_id, n_nodes fetched as in step 9 ...

RelatedObject trackletRo = trackletMetadataRead.getRelatedObjects().getGeffObjects().get( 0 );
String lineageGroup = trackletRo.resolve( trackletGroup );
```

With the two graphs in hand, the joins are plain maps: tracklet id → lineage id and size, then lineage id → tracklet count. The read-back of the tutorial follows the chain from each detection to its lineage:

```
Tracking graph: core.geff (17 nodes, 15 edges)
 - track_node_props: {tracklet=tracklet_id}
 - related object: geff, path: tracklet.geff, node prop: tracklet_id

Iterating over the detections, following the chain node -> tracklet -> lineage:
 - cell 0 (frame 0, x=10.5, y=20.5): tracklet 1 -> lineage 1 (3 tracklets)
 - cell 1 (frame 1, x=12.0, y=20.0): tracklet 1 -> lineage 1 (3 tracklets)
 - cell 2 (frame 2, x=14.0, y=21.0): tracklet 1 -> lineage 1 (3 tracklets)
 - cell 3 (frame 3, x=16.5, y=20.5): tracklet 1 -> lineage 1 (3 tracklets)
 - cell 4 (frame 4, x=18.0, y=22.0): tracklet 2 -> lineage 1 (3 tracklets)
 - cell 5 (frame 5, x=20.0, y=23.0): tracklet 2 -> lineage 1 (3 tracklets)
 - cell 6 (frame 6, x=22.5, y=22.5): tracklet 2 -> lineage 1 (3 tracklets)
 - cell 7 (frame 4, x=16.0, y=19.0): tracklet 3 -> lineage 1 (3 tracklets)
 - cell 8 (frame 5, x=14.5, y=18.0): tracklet 3 -> lineage 1 (3 tracklets)
 - cell 9 (frame 6, x=13.0, y=17.5): tracklet 3 -> lineage 1 (3 tracklets)
 - cell 10 (frame 0, x=40.0, y=21.0): tracklet 4 -> lineage 2 (1 tracklets)
 - cell 11 (frame 1, x=41.0, y=21.0): tracklet 4 -> lineage 2 (1 tracklets)
 - cell 12 (frame 2, x=42.0, y=21.0): tracklet 4 -> lineage 2 (1 tracklets)
 - cell 13 (frame 3, x=43.0, y=21.0): tracklet 4 -> lineage 2 (1 tracklets)
 - cell 14 (frame 4, x=44.0, y=21.0): tracklet 4 -> lineage 2 (1 tracklets)
 - cell 15 (frame 5, x=45.0, y=21.0): tracklet 4 -> lineage 2 (1 tracklets)
 - cell 16 (frame 6, x=46.0, y=21.0): tracklet 4 -> lineage 2 (1 tracklets)

Tracklet graph: core.geff/tracklet.geff (4 nodes, 2 edges)
 - track_node_props: {lineage=lineage_id}
 - tracklet 1: lineage 1, 4 nodes
 - tracklet 2: lineage 1, 3 nodes
 - tracklet 3: lineage 1, 3 nodes
 - tracklet 4: lineage 2, 7 nodes

Lineage graph: core.geff/tracklet.geff/lineage.geff (2 nodes, 0 edges)
 - related objects: none, the geffception chain ends here
 - lineage 1: 3 tracklets
 - lineage 2: 1 tracklets
```

The fork is now answerable from two hops up: the daughters (tracklets 2 and 3) share the lineage of their parent (tracklet 1), and the per-lineage property lives in `lineage.geff` alone, unduplicated.
