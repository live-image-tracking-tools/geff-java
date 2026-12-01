## Step 4 — Missing values

In the previous step, every node had a sphere radius. In practice, the data is often incomplete: some nodes have no radius measured yet, and writing `0` or `-1` as a stand-in would corrupt the meaning of the data. GEFF handles this with *optional* properties: a property can declare that it is missing for a subset of the elements. In geff-java, this is expressed by the *boxed type* of the accessor: a `Double`-returning accessor — rather than a primitive `double` one — makes the property optional, and a `null` return value marks the value as missing.

The full source is `Tutorial04MissingValues`. It is the sphere tutorial of step 3, with one node stripped of its radius.

Here is the full program:

```java
import java.util.List;
import java.util.function.Supplier;

import org.apache.commons.io.FileUtils;
import org.janelia.saalfeldlab.n5.N5Reader;
import org.janelia.saalfeldlab.n5.N5Writer;
import org.litt.geff.GeffException;
import org.litt.geff.GeffMetadata;
import org.litt.geff.io.GeffPropertyWriter;
import org.litt.geff.io.IoUtils;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.GeffProperty;
import org.litt.geff.props.Maybe;
import org.litt.geff.props.Suppliers;

import net.imglib2.type.numeric.real.DoubleType;

// A 3D point, whose radius may be missing.
record Point( long id, double x, double y, double z, Double radius )
{}
```

The radius field is a boxed `Double`, not a primitive `double` — that alone is the optionality signal. The middle node has no radius yet, and Java expresses it the native way: `null`.

```java
final List< Point > points = List.of(
        new Point( 0, 1., 2., 3., 0.5 ),
        new Point( 1, 4., 5., 6., null ), // no radius!
        new Point( 2, 7., 8., 9., 0.7 ) );
```

```
graph:						(0)      ->   (1)      ->   (2)
position:              (1, 2, 3)   (4, 5, 6)   (7, 8, 9)
radius:                   0.5        —           0.7
```

### The writer: the field type does the work

The registration code is unchanged from step 3. Because `Point::radius` returns a boxed `Double`, the writer picks the nullable overload automatically:

```java
final GeffPropertyWriter< Point > nodeWriter = new GeffPropertyWriter<>( points, ElementType.NODE );
nodeWriter.id( Point::id )
        .add( "x", Point::x )
        .add( "y", Point::y )
        .add( "z", Point::z )
        .add( "radius", Point::radius );
```

A nullable accessor makes the property *optional*. On disk, this adds a companion dataset next to the values: `nodes/props/radius/missing`, a boolean array with one flag per node, `true` where the value is missing. The values dataset itself keeps a slot for every node — the missing ones hold a filler value that must not be read. If the accessor never returns `null`, no mask is written at all: the container is byte-identical to that of a plain, always-present property. Optionality is thus a fact of the *data*, not a declaration to maintain.

The boxed flavors cover every primitive: `Byte`, `Short`, `Integer`, `Long`, `Float`, `Double`, `Boolean`. For arrays and variable-length shape properties (meshes, polygons), optionality is expressed with the `Maybe` array accessors instead, since there the unit of presence is the whole array. And the sphere tagging needs no change at all: a sphere is allowed to have no radius on some of its nodes.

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

### Reading optional values

Reading works the same way as before, with two additions: the property reports that it is optional, and the values are read through a *Maybe supplier*, whose `isPresent()` tells whether the current element has a value:

```java
final GeffProperties nodeProps = IoUtils.loadProperties( n5, ElementType.NODE );

@SuppressWarnings( "unchecked" )
final GeffProperty< DoubleType > radiusProp = ( GeffProperty< DoubleType > ) nodeProps.properties().get( "radius" );
System.out.println( "Is the radius property optional? " + radiusProp.isOptional() );

final Supplier< Maybe.MaybeDouble > radius = Suppliers.asMaybeDoubleSupplier( radiusProp );
final java.util.function.LongSupplier id = Suppliers.asLongSupplier( nodeProps.id() );
for ( int i = 0; i < nodeProps.numElements(); i++ )
{
    nodeProps.elementIndex().set( i );
    final Maybe.MaybeDouble r = radius.get();
    System.out.println( " - node " + id.getAsLong() + ": radius = "
            + ( r.isPresent() ? "" + r.get() : "(missing)" ) );
}
```

Note that `r.get()` throws if the value is absent — as with `Optional`, only call it after checking `isPresent()`.

Running the tutorial prints:

```
GEFF version: 1.3
Directed graph? true
Node properties (id excluded): [x, y, z, radius]
Is the radius property optional? true

Iterating over the nodes:
 - node 0: radius = 0.5
 - node 1: radius = (missing)
 - node 2: radius = 0.7
```

### The file on disk

The only structural difference is the extra array in the `radius` property group:

```sh
❯ tree samples/tutorial/spheres-missing.zarr
samples/tutorial/spheres-missing.zarr
├── nodes
│   ├── ids
│   │   ├── ...
│   ├── props
│   │   ├── radius
│   │   │   ├── missing
│   │   │   │   ├── ...
│   │   │   ├── values
│   │   │   │   ├── ...
│   │   │   └── zarr.json
│   │   ├── x
│   │   │   ├── ...
│   │   ├── y
│   │   │   ├── ...
│   │   ├── z
│   │   │   ├── ...
│   │   └── zarr.json
│   └── zarr.json
└── zarr.json
```

The `missing` array is a `bool` array, one flag per node, `fill_value: false` — absent flags mean "present", which keeps the missing array itself small when only a few values are missing. The metadata `zarr.json` looks exactly as in step 3: an optional property is not marked in the manifest; optionality is a property of the *datasets*, not of the metadata entry.

> **Note for cross-language checks.** The geff-python version used in this project's cross-language tests (1.4.0.1.3) cannot *read* a geff container that has no `edges` group — its reader unconditionally expects one, independently of what the file contains. The file this tutorial writes is structurally valid; only the python-side round-trip check is inconclusive until that reader limitation is lifted. The Java-side behavior is covered by the test suite (`GeffValidatorTest.testValidSphere`: missing radii are skipped by the sphere validator).
