## Step 6 — Axes metadata

The main purpose of GEFF is to store and represent data from tracking objects in time-lapse sequences. The nodes of the graph are detections, and their position and time are just properties like any other. But a bare `x` property does not say in which unit its values are expressed, and a bare `t` does not say how much real time separates two acquisitions. The **axes** metadata is where this is declared: it names the spatio-temporal properties of the graph and gives them a type and a unit.

This step is short, because axes are pure metadata: they change nothing about how the properties are written or read, only how they are *interpreted*. The full source is `Tutorial06Axes`. We will write a graph of detections in a 2D time-lapse movie, with coordinates in micrometers and times in seconds, and the axes stating these units.

```java
// A detection in a 2D time-lapse movie. The `x` and `y` coordinates
// are in micrometers, and `t` is the acquisition time in seconds:
// the physical units, as one gets from a calibrated tracking.
record Spot( long id, double x, double y, double t )
{}

List< Spot > spots = List.of(
    new Spot( 0, 10.5, 20.5, 5.0 ),
    new Spot( 1, 12.0, 21.0, 5.0 ),
    new Spot( 2, 11.0, 20.8, 5.7 ),
    new Spot( 3, 12.5, 21.5, 5.7 ) );
```

Writing the data itself is classic:

```java
GeffPropertyWriter< Spot > writer = new GeffPropertyWriter<>( spots, ElementType.NODE );
writer.id( Spot::id )
        .add( "x", Spot::x )
        .add( "y", Spot::y )
        .add( "t", Spot::t );
```

The property values are stored in **physical units**, and the axis is what states which one. Our data: 4 detections in a 512x512 movie of 10 frames, acquired at 0.7 second intervals; the pixel size is 0.4 micrometer, so the field of view is 204.8 micrometers, and the first frame was acquired 5 seconds after the beginning of the experiment.

### Declaring the axes

The axes are declared in the metadata. An axis has a **name**, a **type** (`space`, `time` or `channel`), a **unit** and optional **bounds**:

```java
GeffAxis x = GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER, 0., 204.8 );
GeffAxis y = GeffAxis.createSpaceAxis( "y", GeffAxis.UNIT_MICROMETER, 0., 204.8 );
GeffAxis t = GeffAxis.createTimeAxis( "t", GeffAxis.UNIT_SECOND, 5., 11.3 );
```

Read this as follows:

- The **name is not decorative**: it must match the identifier of a property of the graph, for that property is the one that carries the position along this axis. Our properties are named `x`, `y` and `t` accordingly.
- The **unit** is the unit the property values are expressed in: micrometers for the position, seconds for the acquisition time. GeffAxis defines constants for the common ones (`UNIT_MICROMETER`, `UNIT_SECOND`, `UNIT_PIXEL`, `UNIT_MILLIMETER`); any unit string is accepted.
- The **bounds** are optional. They describe the extent of the acquisition *in the axis unit*: the 204.8 micrometers of the field of view, and the 6.3 seconds of acquisition (`[5.0, 11.3]`, since the first frame was acquired at t=5 s).

The axes are then passed to the metadata builder, together with the **display hints** that tell a viewer how to display the graph (which axis is horizontal, vertical, depth and time; the horizontal and vertical hints are mandatory):

```java
GeffMetadata metadata = writer.newMetadataBuilder()
        .axes( x, y, t )
        .displayHints( new GeffDisplayHints( "x", "y", null, "t" ) )
        .build();
```

The write itself is unchanged.

### The display hints

The `display_hints` metadata is GEFF's suggestion to a viewer: which axes to map onto the horizontal and vertical dimensions of the screen, onto depth, and onto time. It has four fields: `display_horizontal` and `display_vertical` (required by the specification), `display_depth` and `display_time` (optional; in our 2D example the depth hint is `null` because the movie has no z axis, and the time hint points at `t`). Each field is the *name of a declared axis*, not a property of its own. The Java mirror is `GeffDisplayHints`, whose constructor takes the four values in that order:

```java
GeffDisplayHints hints = new GeffDisplayHints( "x", "y", null, "t" );
```

Java-GEFF validates them at `build()` time: the horizontal and vertical hints must not be empty, and when axes are declared, every non-null hint must name a declared axis (`GeffMetadata.validate()`). Note that the hints are purely advisory: they change nothing about how the data is stored or read, they only steer rendering: a viewer that honors them plots the `x` property horizontally, the `y` property vertically, and plays the movie along `t`.

### What lands on disk

The axes live in the `geff` attribute of the container root, next to the property manifest:

```json
{
  "geff_version": "1.3",
  "directed": true,
  "axes": [
    { "name": "x", "type": "space", "unit": "micrometer", "min": 0.0, "max": 204.8, "scale": null, "scaled_unit": null, "offset": null },
    { "name": "y", "type": "space", "unit": "micrometer", "min": 0.0, "max": 204.8, "scale": null, "scaled_unit": null, "offset": null },
    { "name": "t", "type": "time", "unit": "second", "min": 5.0, "max": 11.3, "scale": null, "scaled_unit": null, "offset": null }
  ],
  "node_props_metadata": { ... },
  "display_hints": {
    "display_horizontal": "x",
    "display_vertical": "y",
    "display_depth": null,
    "display_time": "t"
  }
}
```

> **Not in physical units?** 
> The axis also carries the OME-zarr calibration fields `scale`, `scaled_unit` and `offset`, for data whose values are not in physical units: a value `v` in the graph then maps to `scale * v + offset`, in `scaled_unit` units (e.g. pixel coordinates with a `scale` of 0.4 micrometer per pixel). All three fields are optional and default to the identity transform, so they can be left alone when the values are already physical.

> **Frame index or physical time?** 
> Nothing in the specification forces the time property to be physical. If the acquisition is regular, the idiomatic encoding is the schema's own example: store the frame index in `t`, and declare the axis with the unit `frame` and the frame interval as `scale`: `{"name": "t", "type": "time", "unit": "frame", "scale": "0.7", "scaled_unit": "second"}`. So a reader recovers the physical times as `scale * t + offset`. This is also the encoding that maps most directly onto a data model that carries an integer frame (TrackMate's, for instance), and it loses nothing: the frame *and* the physical time are both recoverable. If instead the acquisition is irregular (real clock timestamps, varying intervals) the `scale` model cannot represent it, and physical times in `t` are the only faithful encoding. You cannot have both under one axis (the axis name identifies a single property), but the other representation can live in the graph as a plain property, without an axis. It just won't be seen by tools that scan for a time axis. Either way, one hard rule: a property that carries an axis must not have missing values.

> **The order of the axes is meaningful.** It defines the dimension order of the array-valued properties of the graph. That applies to the columns of the polygon data, for instance. It also serves as a fallback when aligning a graph with image data that do not declare axes of their own.

### Reading back

The axes and the hints come back with the metadata; the properties are loaded and read as in step 1:

```java
final GeffMetadata readMetadata = GeffMetadata.readFromZarr( path.toString() );

System.out.println( "Axes (in declaration order):" );
for ( final GeffAxis axis : readMetadata.getGeffAxes() )
{
    final StringBuilder sb = new StringBuilder(
            " - " + axis.getName() + " (" + axis.getType() + "), unit: " + axis.getUnit() );
    if ( axis.hasBounds() )
        sb.append( ", bounds: [" + axis.getMin() + ", " + axis.getMax() + "]" );
    System.out.println( sb );
}
System.out.println( "Display hints: " + readMetadata.getDisplayHints() );
```

Since the axes are pure metadata, the values read back are the stored ones; the axis is what tells how to annotate them. Printing each detection with its axis units:

```
Axes (in declaration order):
 - x (space), unit: micrometer, bounds: [0.0, 204.8]
 - y (space), unit: micrometer, bounds: [0.0, 204.8]
 - t (time), unit: second, bounds: [5.0, 11.3]
Display hints: GeffDisplayHint{displayHorizontal='x', displayVertical='y', displayTime='t'}

Iterating over the detections:
 - spot 0: x=10.5 micrometer, y=20.5 micrometer, t=5.0 second
 - spot 1: x=12.0 micrometer, y=21.0 micrometer, t=5.0 second
 - spot 2: x=11.0 micrometer, y=20.8 micrometer, t=5.7 second
 - spot 3: x=12.5 micrometer, y=21.5 micrometer, t=5.7 second
```

(This is why step 5 promised that the polygon shape would need the axes: its validator checks that the points of a polygon have as many coordinates as there are *spatial* axes, and the polygon coordinates are relative to the position of the node along those axes.)
