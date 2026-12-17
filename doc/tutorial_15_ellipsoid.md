## Step 15 — Ellipsoids

Step 3 gave nodes a spherical shape. A sphere is defined by a single positive number, its radius. An ellipsoid is the next step in expressiveness: it is defined by a (d, d) **covariance matrix**, where d is the number of spatial dimensions. The matrix must be symmetric and positive-definite; its eigenvalues are the squared semi-axis lengths, and its eigenvectors the ellipsoid axis orientations. Shape properties are ordinary properties from a storage point of view (https://liveimagetrackingtools.org/geff/latest/specification/), so an ellipsoid is a matrix property on nodes, tagged in the metadata through the `geff/ellipsoid` attribute. The full source is `Tutorial15Ellipsoid`.

We write four cells, two of which have ellipsoid shapes, then read them back and validate the file. This is also the first tutorial to use `GeffValidator`, so we take the opportunity to introduce it. Finally we deliberately corrupt the covariances of a second file and see the validator report the violations, before and after the file is written.

### The cells

Four cells, three of which have a measured shape. The covariance of the last one is missing: it is an optional property, exactly like the radius of step 4. The ellipsoid API takes the matrix as a flat array in C order (numpy: last dimension fastest): the 9 values of a 3x3 matrix, row-major, so the entry at row r, column c sits at position 3*r + c.

```java
record Cell( long id, double x, double y, double z, double[] covariance )
{}

double[] diag = { 1., 0., 0., 0., 4., 0., 0., 0., 0.25 }; // diag(1, 2^2, 0.5^2)
double[] rotated = { 2.5, -1.5, 0., -1.5, 2.5, 0., 0., 0., 1. }; // Rz(45) diag(4,1,1) Rz(45)^T
double[] round = { 0.25, 0., 0., 0., 0.25, 0., 0., 0., 0.25 }; // 0.5^2 * identity

List< Cell > cells = List.of(
        new Cell( 0, 10., 20., 30., diag ),
        new Cell( 1, 40., 20., 30., rotated ),
        new Cell( 2, 70., 20., 30., round ),
        new Cell( 3, 100., 20., 30., null ) );
```

The first cell is axis-aligned with semi-axes 1, 2 and 0.5 (the covariance eigenvalues are their squares). The second is the same ellipsoid stretched along x and rotated by 45 degrees around z. The third is a sphere of radius 0.5, the degenerate ellipsoid.

### The writer: a fixed-length matrix property

The covariance registers with a new `add()` overload, the **fixed-length n-dimensional** one. It takes the per-element dimensions in numpy order (slowest axis first), and every element's entry must be a flat array of exactly 9 values. A null return value marks the entry as missing, as everywhere:

```java
GeffPropertyWriter< Cell > nodeWriter = new GeffPropertyWriter<>( cells, ElementType.NODE );
nodeWriter.id( Cell::id )
        .add( "x", Cell::x )
        .add( "y", Cell::y )
        .add( "z", Cell::z )
        .add( "covariance3d", Cell::covariance, new long[] { 3, 3 } );
```

The result on disk is a plain Zarr array of shape `(4, 3, 3)`: one (3, 3) matrix per node. This is the most natural storage for a matrix whose shape is known in advance, and it is what geff-python writes and reads for the ellipsoid shape.

### The metadata: axes and the ellipsoid tag

Tagging the property mirrors step 3:

```java
GeffMetadata metadata = GeffMetadata.builder()
        .fillFrom( nodeWriter )
        .axes( x, y, z )
        .ellipsoid( "covariance3d" )
        .build();
```

One thing is new compared to the sphere: the ellipsoid check needs the **spatial axes**. The validator derives d, the matrix dimension, from the number of spatial axes declared in the metadata, so we declare x, y and z as space axes with a unit, as in step 6:

```java
GeffAxis x = GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER );
GeffAxis y = GeffAxis.createSpaceAxis( "y", GeffAxis.UNIT_MICROMETER );
GeffAxis z = GeffAxis.createSpaceAxis( "z", GeffAxis.UNIT_MICROMETER );
```

### Reading the shape back

The ellipsoid property loads like any other, and its per-element value is a (3, 3) matrix. Note `getAt( p, q )` takes imglib2 indices, where dimension 0 is the fastest one, and the imglib2 dimensions are the numpy ones reversed: dimension 0 is the matrix **column**, dimension 1 the matrix **row**. So `getAt( c, r )` returns the entry at row r, column c.

```java
GeffProperties nodeProps = PropertyReader.loadProperties( n5, ElementType.NODE );
@SuppressWarnings( "unchecked" )
GeffProperty< DoubleType > covariance = ( GeffProperty< DoubleType > ) ( GeffProperty< ? > ) nodeProps.property( "covariance3d" );

for ( int i = 0; i < covariance.numElements(); ++i )
{
    covariance.elementIndex().set( i );
    if ( covariance.isMissing() )
    {
        System.out.println( i + ": missing covariance" );
        continue;
    }
    System.out.println( i + ": covariance =" );
    for ( int r = 0; r < 3; ++r )
    {
        System.out.println( "        [ " + covariance.getAt( 0, r ).get() + ", "
                + covariance.getAt( 1, r ).get() + ", "
                + covariance.getAt( 2, r ).get() + " ]" );
    }
}
```

Running the tutorial prints:

```
covariance.numElements() = 4
covariance.numDimensions() = 2
covariance.isOptional() = true

0: covariance =
        [ 1.0, 0.0, 0.0 ]
        [ 0.0, 4.0, 0.0 ]
        [ 0.0, 0.0, 0.25 ]
1: covariance =
        [ 2.5, -1.5, 0.0 ]
        [ -1.5, 2.5, 0.0 ]
        [ 0.0, 0.0, 1.0 ]
2: covariance =
        [ 0.25, 0.0, 0.0 ]
        [ 0.0, 0.25, 0.0 ]
        [ 0.0, 0.0, 0.25 ]
3: missing covariance
```

### Validation

This is the first tutorial to use **`GeffValidator`**: the tool that checks a GEFF file, or a graph held in memory, against the specification. Earlier tutorials met its cousins: the metadata builder validates itself at `build()` time (step 6), and the writer pre-flights the mesh data it is about to write (step 8). What is new here is the full check, over the property **data** as well: per element, the covariance must be a (d, d) matrix with d the number of spatial axes, finite, symmetric and positive-definite (checked through a Cholesky decomposition). Missing elements are skipped.

The validator has two entry points:

- `GeffValidator.validate( N5Reader )` opens the metadata and the properties of a file itself: use it to check a file on disk.
- `GeffValidator.validate( GeffMetadata, GeffProperties )` checks an in-memory graph, and takes the edges properties as an optional third argument: use it **before writing**.

Both return a `GeffValidationReport` and **never throw**. The report collects ALL the violations found in one pass: `isValid()` says whether there were none; `errors()` lists them, each a `GeffValidationError` with the name of the check, a message, and the element index it concerns (-1 for metadata-level problems); and `throwIfInvalid()` throws an **unchecked** `GeffValidationException` carrying the report, for callers that just want to fail.

Checking the file we just wrote:

```java
GeffValidationReport report = GeffValidator.validate( n5 );
System.out.println( "\nValid file: isValid() = " + report.isValid() );
// prints:
// Valid file: isValid() = true
```

### A corrupt file, caught by the validator

Note that the WRITE side does not check ellipsoid data: only meshes are validated by the writer before writing. So nothing prevents us from writing a file with bad covariances and letting the validator catch them. The tutorial writes a second, deliberately corrupt file, in which element 0 has a non-symmetric matrix and element 2 a matrix with a negative eigenvalue:

```java
List< Cell > corruptCells = List.of(
        // not symmetric:
        new Cell( 0, 10., 20., 30., new double[] { 1., 1., 0., 0., 1., 0., 0., 0., 1. } ),
        new Cell( 1, 40., 20., 30., rotated ),
        // not positive-definite:
        new Cell( 2, 70., 20., 30., new double[] { 1., 0., 0., 0., -1., 0., 0., 0., 1. } ),
        new Cell( 3, 100., 20., 30., null ) );
```

And we do not even have to write the file first: the **in-memory entry point** takes the metadata and the properties, harvested by the writer with `createGeffProperties()`, and reports the same violations. Checking before writing is the point of this entry point: an application can refuse to persist a graph it knows is wrong.

```java
GeffValidationReport memoryReport = GeffValidator.validate( corruptMetadata, corruptWriter.createGeffProperties() );
System.out.println( "\nCorrupt graph in memory: isValid() = " + memoryReport.isValid() );
for ( GeffValidationError error : memoryReport.errors() )
    System.out.println( "  error: " + error );
// prints:
// Corrupt graph in memory: isValid() = false
//   error: [ellipsoid] Ellipsoid covariance matrices must be symmetric. (element 0)
//   error: [ellipsoid] Ellipsoid covariance matrices must be positive-definite. (element 0)
//   error: [ellipsoid] Ellipsoid covariance matrices must be positive-definite. (element 2)
```

Once the file is written, the file-level entry point reports the same:

```java
try (N5Reader n5 = IoUtils.openZarrReader( corruptPath.toString() ))
{
    GeffValidationReport report = GeffValidator.validate( n5 );
    System.out.println( "\nCorrupt file: isValid() = " + report.isValid() );
    for ( GeffValidationError error : report.errors() )
        System.out.println( "  error: " + error );
    // prints the same three errors
}
```

Element 0 fails TWO checks: its matrix is not symmetric, and as a consequence it is not positive-definite either, since the Cholesky decomposition fails on a non-symmetric matrix. Element 2 has a negative eigenvalue and fails only the positive-definite check. The report aggregates everything: no fail-fast, all the violations are listed, so fixing the data is a single pass.

### The file on disk

The covariance values array is a plain 3D Zarr array, one matrix per node:

`❯ cat samples/tutorial/ellipsoids.zarr/nodes/props/covariance3d/values/zarr.json`

```json
{
  "shape": [
    4,
    3,
    3
  ],
  "data_type": "float64",
  ...
}
```

And the metadata carries the tag next to the axes (null fields elided):

```json
{
  "attributes": {
    "geff": {
      "geff_version": "1.3",
      "directed": true,
      "axes": [ { "name": "x", "type": "space", "unit": "micrometer" },
                { "name": "y", "type": "space", "unit": "micrometer" },
                { "name": "z", "type": "space", "unit": "micrometer" } ],
      "ellipsoid": "covariance3d"
    }
  }
}
```
