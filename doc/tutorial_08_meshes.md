## Step 8 — Meshes

The mesh is the most complex shape GEFF knows: each node can carry a whole triangulated surface:

- a set of 3D **vertices** 
- and the list of **triangles** that connect them, 
- plus optional normals. 

Like the polygon of step 5, this is stored as *var-length* properties (a node's mesh can have any number of vertices); like everything spatial, it is interpreted along the spatial *axes* of step 6. The mesh specification adds two rules of its own:

- the vertex positions are **relative** to the spatial position of the node: they are offsets from the node's `x`, `y`, `z` properties, expressed in the unit of the spatial axes;
- meshes define **3D** shapes: the graph must declare exactly 3 spatial axes, and the columns of the vertex array follow them.

The full source is `Tutorial08Meshes`. We will write 3 cells in 3D, two carrying a tetrahedral surface mesh and one with no mesh at all. For the example data we need a small mesh generator:

```java
/**
 * The vertices of a tetrahedron centered on (cx, cy, cz) with the given
 * circumradius, interleaved x,y,z: the smallest possible closed 3D
 * shape, with 4 vertices and 4 triangular faces.
 */
private static float[] tetra( double cx, double cy, double cz, double r )
{
    final double k = r / Math.sqrt( 3 );
    return new float[] {
            ( float ) ( cx + k ), ( float ) ( cy + k ), ( float ) ( cz + k ),
            ( float ) ( cx + k ), ( float ) ( cy - k ), ( float ) ( cz - k ),
            ( float ) ( cx - k ), ( float ) ( cy + k ), ( float ) ( cz - k ),
            ( float ) ( cx - k ), ( float ) ( cy - k ), ( float ) ( cz + k ) };
}

private static final long[] TETRA_TRIS = { 0, 1, 2, 0, 1, 3, 0, 2, 3, 1, 2, 3 };
```

The data model:

```java
// A cell with its centroid in 3D, and its surface mesh. The mesh
// vertices are relative to the cell centroid: offsets from (x, y, z),
// in the unit of the spatial axes. A null vertex array means the
// cell has no mesh at all.
record Cell( long id, double x, double y, double z, float[] verts, long[] tris )
{}

List< Cell > cells = List.of(
        new Cell( 0, 10.5, 20.5, 30.5, tetra( 10.5, 20.5, 30.5, 2.0 ), TETRA_TRIS ),
        new Cell( 1, 12.0, 21.0, 31.0, tetra( 12.0, 21.0, 31.0, 1.0 ), TETRA_TRIS ),
        new Cell( 2, 11.0, 20.8, 30.8, null, null ) );
```

### Registering the mesh

The centroid properties are registered as in step 1, and the mesh is registered with a **single call**:

```java
GeffPropertyWriter< Cell > writer = new GeffPropertyWriter<>( cells, ElementType.NODE );
writer.id( Cell::id )
        .add( "x", Cell::x )
        .add( "y", Cell::y )
        .add( "z", Cell::z );
writer.addMesh( Cell::verts, Cell::tris );
```

`addMesh` does three things:

- it registers the mesh properties behind the scenes: `mesh_vertices` and `mesh_triangles`, optionally `mesh_vertex_normals` and `mesh_triangle_normals`. The 'dtypes' and shapes mandated by the specification are set as well: vertices as var-length `float32` (the *double* flavor of `addMesh` uses `float64`), triangles as var-length `int64`;
- it returns the `MeshMetadata` naming those properties, for callers that want to inspect or amend it — we don't need it here, for the metadata builder picks it up from the writer by itself;
- it makes the write validate the mesh before anything lands on disk.

**Formatting the mesh data.** The accessors must return *flat, row-major* arrays, the same interleaved convention as any var-length property of step 5, applied to 3-column arrays. 
- The vertices accessor returns a `float[]` of `3 * V` values for `V` vertices, interleaved: `[x0, y0, z0, x1, y1, z1, ...]`, the row-major flattening of a `(V, 3)` array whose columns follow the spatial axes (or `vertex_axes`, if it is set). 
- The triangles accessor returns a `long[]` of `3 * T` values for `T` triangles, interleaved the same way; each value is the index of a vertex in the vertex array, in `[0, V)`, and the three indices of a triangle must be distinct. The three indices of a face are read in the order you store them: they define which vertices make up the triangle, and the specification does not prescribe a winding-orientation convention. 
- When normals are registered, they follow the same rule one dimension down: one 3-value vector per vertex for the vertex normals (same layout as the vertices), one per triangle for the triangle normals, all values finite. On the read side (step 5 again), the arrays come back as ImgLib2 RAIs of dims `(3, V)` (coordinate dimension fastest) so transpose mentally when going from a column-major source.

The accessors are nullable, as everywhere since step 4: a `null` array means the element has no mesh, and **all** the mesh properties must be null together for such elements. This is checked at write time. The write-time validation also covers the other mesh rules: at least 3 vertices, at least 1 triangle, triangle indices in bounds and distinct, normals matching the shape of their reference arrays. A mesh violating any of these fails the write with an `IllegalArgumentException`.

> **More than vertices and triangles.** `addMesh` has a 3-argument flavor adding vertex normals, and a 4-argument flavor adding both vertex and triangle normals. Normals are optional per the specification, and their unit is the one of the spatial axes, like the vertices.

The metadata: meshes are 3D, so the graph must declare exactly 3 spatial axes (step 6). The columns of the vertex array follow them. The builder picks up the mesh metadata from the writer:

```java
GeffMetadata metadata = writer.newMetadataBuilder()
        .axes(
                GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER ),
                GeffAxis.createSpaceAxis( "y", GeffAxis.UNIT_MICROMETER ),
                GeffAxis.createSpaceAxis( "z", GeffAxis.UNIT_MICROMETER ) )
        .build();
```

The write is unchanged. On disk, the manifest shows the mesh properties with their spec dtypes, and the `mesh` section names them:

```json
{
  "geff_version": "1.3",
  "directed": true,
  "axes": [ { "name": "x", "type": "space", "unit": "micrometer", ... },
            { "name": "y", "type": "space", "unit": "micrometer", ... },
            { "name": "z", "type": "space", "unit": "micrometer", ... } ],
  "node_props_metadata": {
    "x": { "identifier": "x", "dtype": "float64", "varlength": false },
    "y": { "identifier": "y", "dtype": "float64", "varlength": false },
    "z": { "identifier": "z", "dtype": "float64", "varlength": false },
    "mesh_vertices":  { "identifier": "mesh_vertices",  "dtype": "float32", "varlength": true },
    "mesh_triangles": { "identifier": "mesh_triangles", "dtype": "int64",   "varlength": true }
  },
  "mesh": {
    "vertices": "mesh_vertices",
    "triangles": "mesh_triangles",
    "vertex_normals": null,
    "triangle_normals": null,
    "vertex_axes": null
  }
}
```

The `vertex_axes` field of the mesh metadata is optional: `null` means the vertex columns follow the spatial axes in their declaration order. It exists for meshes whose vertex columns are ordered differently, e.g. `["y", "x", "z"]`, but the axes must then all be declared.

### Reading back

The mesh specification comes back with the metadata, and the mesh properties load as any var-length property of step 5:

```java
GeffMetadata readMetadata = GeffMetadata.readFromZarr( path.toString() );
MeshMetadata readMesh = readMetadata.getMesh();
System.out.println( "Mesh specification:" );
System.out.println( " - vertices property: " + readMesh.getVertices() );
System.out.println( " - triangles property: " + readMesh.getTriangles() );
System.out.println( " - vertex normals property: " + readMesh.getVertexNormals() );
System.out.println( " - triangle normals property: " + readMesh.getTriangleNormals() );
System.out.println( " - vertex axes: " + readMesh.getVertexAxes() );

GeffProperties nodeProps = PropertyReader.loadProperties( n5, ElementType.NODE );
GeffProperty< FloatType > verts =
        ( GeffProperty< FloatType > ) nodeProps.properties().get( readMesh.getVertices() );
GeffProperty< LongType > tris =
        ( GeffProperty< LongType > ) nodeProps.properties().get( readMesh.getTriangles() );
```

(The `@SuppressWarnings( "unchecked" )` casts are elided here.) Then iterate as in step 5. A `null` mesh shows up as a missing value:

```java
for ( int i = 0; i < nodeProps.numElements(); i++ )
{
    nodeProps.elementIndex().set( i );
    if ( verts.isMissing() )
    {
        System.out.println( " - cell " + nodeProps.id().getAt().getInteger() + ": (no mesh)" );
        continue;
    }
    long nVerts = verts.values().dimension( 1 );
    long nTris = tris.values().dimension( 1 );
    System.out.println( " - cell " + nodeProps.id().getAt().getInteger()
            + ": mesh with " + nVerts + " vertices, " + nTris + " triangles" );
    System.out.println( "     - vertex 0: (" + verts.getAt( 0, 0 ).get() + ", "
            + verts.getAt( 1, 0 ).get() + ", " + verts.getAt( 2, 0 ).get() + ")" );
    System.out.println( "     - triangle 0: [" + tris.getAt( 0, 0 ).get() + ", "
            + tris.getAt( 1, 0 ).get() + ", " + tris.getAt( 2, 0 ).get() + "]" );
}
```

Running it prints:

```
Mesh specification:
 - vertices property: mesh_vertices
 - triangles property: mesh_triangles
 - vertex normals property: null
 - triangle normals property: null
 - vertex axes: null

Iterating over the cells:
 - cell 0: mesh with 4 vertices, 4 triangles
     - vertex 0: (11.6547, 21.654701, 31.654701)
     - triangle 0: [0, 1, 2]
 - cell 1: mesh with 4 vertices, 4 triangles
     - vertex 0: (12.577351, 21.57735, 31.57735)
     - triangle 0: [0, 1, 2]
 - cell 2: (no mesh)
```

Note vertex 0 of cell 0: `(10.5 + 1.1547, 20.5 + 1.1547, 30.5 + 1.1547)` — the offset of the tetrahedron vertex from the cell centroid, with `1.1547 = 2 / √3`. The vertices are stored relative to the node position, exactly as the specification says; the absolute position of the vertex in space is the centroid plus the offset. The `float32` storage also shows: the values are the 7-significant-digit rounding of the exact sums.

> **Validating shapes.** The same validator the write uses is available to readers: `GeffValidator.validateMesh( metadata, props )` re-checks the whole mesh specification of a loaded graph: 3 spatial axes, property presence, missing-mask consistency across the mesh properties, array shapes, index bounds, degenerate triangles, finite values. It is exercised in `GeffPropertyWriterMeshTest` and `GeffValidatorTest`.
