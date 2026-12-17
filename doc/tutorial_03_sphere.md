## Step 3 — Spheres

So far our nodes are featureless points. GEFF lets you give graph elements a **shape**: a node can be represented as a point, a sphere, an ellipsoid, a 2D polygon or a 3D mesh, and the metadata states using special fields which properties encode the shape (https://liveimagetrackingtools.org/geff/latest/specification/). This step introduces the simplest of these shapes: the **sphere**. The full source is `Tutorial03Sphere`.

A sphere needs a single thing: a **radius**. And a radius is just another scalar node property. Specifying the shape is a *metadata* concern: we tag one of the properties we already write.

Here is the full program:

```java
import java.util.List;

import org.apache.commons.io.FileUtils;
import org.janelia.saalfeldlab.n5.N5Reader;
import org.janelia.saalfeldlab.n5.N5Writer;
import org.litt.geff.GeffException;
import org.litt.geff.GeffMetadata;
import org.litt.geff.io.GeffPropertyWriter;
import org.litt.geff.io.IoUtils;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.GeffProperties;

record Point( long id, double x, double y, double z, double radius )
{}
```

(We will not add edges in this tutorial for simplicity). The nodes are 3D points now (three spatial coordinates), each with a radius:

```java
final List< Point > points = List.of(
        new Point( 0, 1., 2., 3., 0.5 ),
        new Point( 1, 4., 5., 6., 1. ),
        new Point( 2, 7., 8., 9., 0.7 ) );
```

### The writer: nothing new

The radius registers exactly like the coordinates: a scalar `double` property, one value per node:

```java
final GeffPropertyWriter< Point > nodeWriter = new GeffPropertyWriter<>( points, ElementType.NODE );
nodeWriter.id( Point::id )
        .add( "x", Point::x )
        .add( "y", Point::y )
        .add( "z", Point::z )
        .add( "radius", Point::radius ); // a scalar property on nodes
```

There is no sphere-specific writing code: `radius` is stored as an ordinary `nodes/props/radius/values` dataset, like `x` and `y` before it. What makes it a sphere radius is the **metadata**.

### The metadata: tagging the radius

The sphere shape is specified by naming one property in the metadata. That property must be **scalar** (one value per node) and **non-negative**. Those are the rules a validator will enforce, since a negative radius is not a sphere.

This is done by calling `sphere()` on the metadata builder and passing the name of the property to use for the radius:

```java
final GeffMetadata metadata = GeffMetadata.builder()
        .fillFrom( nodeWriter )
        .sphere( "radius" )
        .build();

try (N5Writer n5 = IoUtils.createZarrWriter( path.toString() ))
{
    nodeWriter.write( n5 );
    metadata.write( n5 );
}
```

### Reading the shape back

The shape comes back with the metadata, as the name of the tagged property:

```java
final GeffMetadata readMetadata = GeffMetadata.readFromZarr( path.toString() );
System.out.println( "GEFF version: " + readMetadata.getGeffVersion() );
System.out.println( "Directed graph? " + readMetadata.isDirected() );

final GeffProperties nodeProps = PropertyReader.loadProperties( n5, ElementType.NODE );
System.out.println( "Node properties (id excluded): " + nodeProps.properties().keySet() );

// Do we have a sphere shape for nodes?
System.out.println( "Property to use for the sphere shape: " + readMetadata.getSphere() );
```

Running the tutorial prints:

```
GEFF version: 1.3
Directed graph? true
Node properties (id excluded): [x, y, z, radius]
Property to use for the sphere shape: radius
```

### The file on disk

The metadata stored in the `zarr.json` file looks like the previous one. But the `attributes` has now a special entry for the sphere shape.

`❯ cat samples/tutorial/spheres.zarr/zarr.json`

```json
{
  "zarr_format": 3,
  "node_type": "group",
  "attributes": {
    "geff": {
      // ...
      "edge_props_metadata": {},
      "sphere": "radius"
    }
  }
}
```

The `"sphere": "radius"` tag is a *reference* to a property, not a dataset. A consumer of this file that understands the sphere shape reads the `radius` property, and draws one ball per node.

### Other shapes

The other shapes (beyond 2D or 3D points with no shape) currently supported by GEFF are the ones commonly used in life science microscopy : 

- **ellipsoids**, defined by a covariance matrix. They are great *e.g.* to represent the nuclei of cells when tracking cells in embryos in developmental biology. 
- **2D polygons**, defined by a list of (x,y) types. They are limited to be simple polygons, but are very useful to represent the contour of cells in 2D.
- **3D meshes** (vertices + triangles). The counterpart of polygons in 3D.

Label images are also used a lot, and require a Zarr images. These other means of representing object shapes are the topic of other tutorials.

