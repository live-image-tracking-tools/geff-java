package org.litt.geff.validate;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.janelia.saalfeldlab.n5.N5Reader;
import org.janelia.saalfeldlab.n5.N5Writer;
import org.janelia.saalfeldlab.n5.imglib2.N5Utils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.litt.geff.GeffAxis;
import org.litt.geff.GeffException;
import org.litt.geff.GeffMetadata;
import org.litt.geff.MeshMetadata;
import org.litt.geff.PropMetadata;
import org.litt.geff.io.GeffPropertyWriter;
import org.litt.geff.io.IoUtils;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.FunctionTypes.ToDoubleArrayFunction;
import org.litt.geff.props.FunctionTypes.ToMaybeDoubleArrayFunction;
import org.litt.geff.props.FunctionTypes.ToMaybeDoubleFunction;
import org.litt.geff.props.FunctionTypes.ToMaybeLongArrayFunction;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.GeffProperty;
import org.litt.geff.props.Maybe;
import org.litt.geff.props.Maybe.MaybeDoubleArray;
import org.litt.geff.props.Maybe.MaybeLongArray;

import net.imglib2.img.array.ArrayImgs;

/**
 * Tests for {@link GeffValidator#validateMesh}: valid meshes pass, and each of
 * the mesh-spec violations (shape, index bounds, degenerate triangles,
 * non-finite values, missing-mask mismatches) is detected with a clear message.
 */
public class GeffValidatorTest
{

	/**
	 * A client object carrying the mesh properties of one node. A {@code null}
	 * array means the property is missing for this node. The shapes are derived
	 * from the array lengths as {@code {length/3, 3}} unless given explicitly.
	 */
	private static record MN( int id,
			double[] verts,
			long[] vshape,
			long[] tris,
			long[] tshape,
			double[] vnorm,
			long[] vnshape,
			double[] tnorm,
			long[] tnshape )
	{}

	private static MN mn( final int id, final double[] verts, final long[] tris, final double[] vnorm, final double[] tnorm )
	{
		final long[] vshape = verts == null ? null : new long[] { verts.length / 3, 3 };
		final long[] tshape = tris == null ? null : new long[] { tris.length / 3, 3 };
		final long[] vnshape = vnorm == null ? null : new long[] { vnorm.length / 3, 3 };
		final long[] tnshape = tnorm == null ? null : new long[] { tnorm.length / 3, 3 };
		return new MN( id, verts, vshape, tris, tshape, vnorm, vnshape, tnorm, tnshape );
	}

	private static MN mn( final int id, final double[] verts, final long[] vshape, final long[] tris, final long[] tshape,
			final double[] vnorm, final double[] tnorm )
	{
		final long[] vnshape = vnorm == null ? null : new long[] { vnorm.length / 3, 3 };
		final long[] tnshape = tnorm == null ? null : new long[] { tnorm.length / 3, 3 };
		return new MN( id, verts, vshape, tris, tshape, vnorm, vnshape, tnorm, tnshape );
	}

	private static record Loaded( GeffMetadata metadata, GeffProperties properties )
	{}

	private static final int D = 3;

	private static final ToMaybeDoubleArrayFunction< MN > vertsFn = n -> n.verts() == null
			? new MaybeDoubleArray()
			: new MaybeDoubleArray( n.verts() );

	private static final ToMaybeLongArrayFunction< MN > trisFn = n -> n.tris() == null
			? new MaybeLongArray()
			: new MaybeLongArray( n.tris() );

	private static final ToMaybeDoubleArrayFunction< MN > vnormFn = n -> n.vnorm() == null
			? new MaybeDoubleArray()
			: new MaybeDoubleArray( n.vnorm() );

	private static final ToMaybeDoubleArrayFunction< MN > tnormFn = n -> n.tnorm() == null
			? new MaybeDoubleArray()
			: new MaybeDoubleArray( n.tnorm() );

	/**
	 * Writes a mesh geff file from the given nodes, writes a matching metadata,
	 * and loads both back — exactly what a real reader would do.
	 *
	 * @param withNormals
	 *            whether the metadata and the file include the (optional)
	 *            vertex and triangle normals properties.
	 * @param numSpaceAxes
	 *            how many spatial axes to declare in the metadata (2 or 3).
	 */
	private static Loaded writeAndLoad(
			final Path dir,
			final String name,
			final List< MN > nodes,
			final boolean withNormals,
			final List< String > vertexAxes,
			final int numSpaceAxes ) throws IOException, GeffException
	{
		final String path = dir.resolve( name ).toString();
		try (N5Writer n5 = IoUtils.createZarrWriter( path ))
		{
			final GeffPropertyWriter< MN > writer = new GeffPropertyWriter<>( nodes, ElementType.NODE )
					.id( ( java.util.function.ToLongFunction< MN > ) n -> n.id(), "<u8" )
					.add( "mesh_vertices", vertsFn, 2, n -> n.vshape() == null ? new long[] { 0, D } : n.vshape() )
					.add( "mesh_triangles", trisFn, 2, n -> n.tshape() == null ? new long[] { 0, D } : n.tshape(), "<i8" );
			if ( withNormals )
				writer
						.add( "mesh_vertex_normals", vnormFn, 2, n -> n.vnshape() == null ? new long[] { 0, D } : n.vnshape() )
						.add( "mesh_triangle_normals", tnormFn, 2, n -> n.tnshape() == null ? new long[] { 0, D } : n.tnshape() );
			writer.write( n5, null, 0 );
		}

		final Map< String, PropMetadata > propsMetadata = withNormals
				? Map.of(
						"mesh_vertices", new PropMetadata( "mesh_vertices", "float64", true, null, null, null ),
						"mesh_triangles", new PropMetadata( "mesh_triangles", "int64", true, null, null, null ),
						"mesh_vertex_normals", new PropMetadata( "mesh_vertex_normals", "float64", true, null, null, null ),
						"mesh_triangle_normals", new PropMetadata( "mesh_triangle_normals", "float64", true, null, null, null ) )
				: Map.of(
						"mesh_vertices", new PropMetadata( "mesh_vertices", "float64", true, null, null, null ),
						"mesh_triangles", new PropMetadata( "mesh_triangles", "int64", true, null, null, null ) );
		final GeffMetadata metadata = new GeffMetadata( "1.3", false );
		if ( numSpaceAxes == 3 )
			metadata.setGeffAxes( List.of(
					GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER ),
					GeffAxis.createSpaceAxis( "y", GeffAxis.UNIT_MICROMETER ),
					GeffAxis.createSpaceAxis( "z", GeffAxis.UNIT_MICROMETER ) ) );
		else
			metadata.setGeffAxes( List.of(
					GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER ),
					GeffAxis.createSpaceAxis( "y", GeffAxis.UNIT_MICROMETER ) ) );
		metadata.setNodePropsMetadata( propsMetadata );
		final MeshMetadata mesh = withNormals
				? new MeshMetadata( "mesh_vertices", "mesh_triangles", "mesh_vertex_normals", "mesh_triangle_normals" )
				: new MeshMetadata( "mesh_vertices", "mesh_triangles" );
		if ( vertexAxes != null )
			mesh.setVertexAxes( vertexAxes );
		metadata.setMesh( mesh );
		GeffMetadata.writeToZarr( metadata, path );

		try (N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			return new Loaded( GeffMetadata.readFromZarr( path ), IoUtils.loadProperties( n5, ElementType.NODE ) );
		}
	}

	private static Loaded writeAndLoad(
			final Path dir,
			final String name,
			final List< MN > nodes,
			final boolean withNormals ) throws IOException, GeffException
	{
		return writeAndLoad( dir, name, nodes, withNormals, null, 3 );
	}

	/**
	 * A well-formed mesh (a tetrahedron plus a second node with no mesh) with
	 * and without normals passes validation.
	 */
	@Test
	@DisplayName( "Valid mesh passes validation" )
	void testValidMesh( @TempDir final Path dir ) throws IOException, GeffException
	{
		// Tetrahedron: 4 vertices, 4 triangles.
		final double[] verts = { 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1 };
		final long[] tris = { 0, 1, 2, 0, 1, 3, 0, 2, 3, 1, 2, 3 };
		final double[] vnorm = { 1, 0, 0, 0, 1, 0, 0, 0, 1, -1, -1, -1 };
		final double[] tnorm = { 0, 0, -1, 0, -1, 0, -1, 0, 0, 1, 1, 1 };

		// With normals.
		final List< MN > nodes = List.of(
				mn( 0, verts, tris, vnorm, tnorm ),
				mn( 1, null, null, null, null ) );
		final Loaded loaded = writeAndLoad( dir, "ok.zarr", nodes, true );
		assertDoesNotThrow( () -> GeffValidator.validateMesh( loaded.metadata(), loaded.properties() ) );

		// Without normals, and with an explicit vertex_axes order (the
		// validator must not depend on it).
		final List< MN > nodes2 = List.of( mn( 0, verts, tris, null, null ) );
		final Loaded loaded2 = writeAndLoad( dir, "ok-no-normals.zarr", nodes2, false, List.of( "z", "y", "x" ), 3 );
		assertDoesNotThrow( () -> GeffValidator.validateMesh( loaded2.metadata(), loaded2.properties() ) );
	}

	@Test
	@DisplayName( "Fewer than 3 spatial axes throws" )
	void testNotThreeSpaceAxes( @TempDir final Path dir ) throws IOException, GeffException
	{
		final List< MN > nodes = List.of(
				mn( 0, new double[] { 0, 0, 0, 1, 0, 0, 0, 1, 0 }, new long[] { 0, 1, 2 }, null, null ) );
		final Loaded loaded = writeAndLoad( dir, "2d.zarr", nodes, false, null, 2 );
		assertTrue( assertThrows( IllegalArgumentException.class, () -> GeffValidator.validateMesh( loaded.metadata(), loaded.properties() ) ).getMessage().contains( "exactly 3 space axes" ) );
	}

	@Test
	@DisplayName( "A mesh property missing from the loaded properties throws" )
	void testMissingProperty( @TempDir final Path dir ) throws IOException, GeffException
	{
		final List< MN > nodes = List.of(
				mn( 0, new double[] { 0, 0, 0, 1, 0, 0, 0, 1, 0 }, new long[] { 0, 1, 2 }, null, null ) );
		final Loaded loaded = writeAndLoad( dir, "missing.zarr", nodes, false, null, 3 );
		// The metadata references mesh_triangles, but the properties were
		// loaded without it (a partial load is allowed by loadProperties).
		loaded.properties().properties().remove( "mesh_triangles" );
		assertTrue( assertThrows( IllegalArgumentException.class, () -> GeffValidator.validateMesh( loaded.metadata(), loaded.properties() ) ).getMessage().contains( "mesh_triangles" ) );
	}

	@Test
	@DisplayName( "Triangles present where vertices are missing throws" )
	void testMissingMaskMismatch( @TempDir final Path dir ) throws IOException, GeffException
	{
		// Node 0: vertices missing, triangles present.
		final List< MN > nodes = List.of(
				mn( 0, null, new long[] { 0, 1, 2 }, null, null ) );
		final Loaded loaded = writeAndLoad( dir, "mask.zarr", nodes, false, null, 3 );
		assertTrue( assertThrows( IllegalArgumentException.class, () -> GeffValidator.validateMesh( loaded.metadata(), loaded.properties() ) ).getMessage().contains( "triangles" ) );
	}

	@Test
	@DisplayName( "Fewer than 3 vertices throws" )
	void testTooFewVertices( @TempDir final Path dir ) throws IOException, GeffException
	{
		final List< MN > nodes = List.of(
				mn( 0, new double[] { 0, 0, 0, 1, 0, 0 }, new long[] { 0, 1 }, null, null ) );
		final Loaded loaded = writeAndLoad( dir, "2verts.zarr", nodes, false, null, 3 );
		assertTrue( assertThrows( IllegalArgumentException.class, () -> GeffValidator.validateMesh( loaded.metadata(), loaded.properties() ) ).getMessage().contains( "at least 3 vertices" ) );
	}

	@Test
	@DisplayName( "Vertices with the wrong column count throw" )
	void testBadVerticesShape( @TempDir final Path dir ) throws IOException, GeffException
	{
		// Declared as 3 entries of 4 columns: 12 values, shape {3, 4}.
		final List< MN > nodes = List.of(
				mn( 0,
						new double[] { 0, 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0 },
						new long[] { 3, 4 },
						new long[] { 0, 1, 2 },
						new long[] { 1, 3 },
						null, null ) );
		final Loaded loaded = writeAndLoad( dir, "4col.zarr", nodes, false, null, 3 );
		assertTrue( assertThrows( IllegalArgumentException.class, () -> GeffValidator.validateMesh( loaded.metadata(), loaded.properties() ) ).getMessage().contains( "3 columns" ) );
	}

	@Test
	@DisplayName( "Zero triangles throws" )
	void testZeroTriangles( @TempDir final Path dir ) throws IOException, GeffException
	{
		final List< MN > nodes = List.of( mn( 0, new double[] { 0, 0, 0, 1, 0, 0, 0, 1, 0 }, new long[] {}, null, null ) );
		final Loaded loaded = writeAndLoad( dir, "notris.zarr", nodes, false, null, 3 );
		assertTrue( assertThrows( IllegalArgumentException.class, () -> GeffValidator.validateMesh( loaded.metadata(), loaded.properties() ) ).getMessage().contains( "at least 1 triangle" ) );
	}

	@Test
	@DisplayName( "Out-of-bounds triangle indices throw" )
	void testOutOfBoundsIndex( @TempDir final Path dir ) throws IOException, GeffException
	{
		// 3 vertices, but a triangle referencing vertex 5.
		final List< MN > nodes = List.of( mn( 0, new double[] { 0, 0, 0, 1, 0, 0, 0, 1, 0 }, new long[] { 0, 1, 5 }, null, null ) );
		final Loaded loaded = writeAndLoad( dir, "oob.zarr", nodes, false, null, 3 );
		assertTrue( assertThrows( IllegalArgumentException.class, () -> GeffValidator.validateMesh( loaded.metadata(), loaded.properties() ) ).getMessage().contains( "[0, 3)" ) );
	}

	@Test
	@DisplayName( "Negative triangle indices throw" )
	void testNegativeIndex( @TempDir final Path dir ) throws IOException, GeffException
	{
		// 3 vertices, but a triangle referencing vertex -1. The triangles are
		// stored with the signed int64 dtype the mesh specification mandates,
		// so a corrupt file can hold negative indices.
		final List< MN > nodes = List.of( mn( 0, new double[] { 0, 0, 0, 1, 0, 0, 0, 1, 0 }, new long[] { 0, -1, 2 }, null, null ) );
		final Loaded loaded = writeAndLoad( dir, "negative.zarr", nodes, false, null, 3 );
		assertTrue( assertThrows( IllegalArgumentException.class, () -> GeffValidator.validateMesh( loaded.metadata(), loaded.properties() ) ).getMessage().contains( "[0, 3)" ) );
	}

	@Test
	@DisplayName( "Degenerate triangles throw" )
	void testDegenerateTriangle( @TempDir final Path dir ) throws IOException, GeffException
	{
		// 4 vertices, one triangle with a repeated index.
		final List< MN > nodes = List.of(
				mn( 0,
						new double[] { 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1 },
						new long[] { 0, 0, 1, 0, 1, 2 }, null, null ) );
		final Loaded loaded = writeAndLoad( dir, "degenerate.zarr", nodes, false, null, 3 );
		assertTrue( assertThrows( IllegalArgumentException.class, () -> GeffValidator.validateMesh( loaded.metadata(), loaded.properties() ) ).getMessage().contains( "distinct" ) );
	}

	@Test
	@DisplayName( "Vertex normals with a different shape than vertices throw" )
	void testNormalsShapeMismatch( @TempDir final Path dir ) throws IOException, GeffException
	{
		// 4 vertices with matching triangle normals, but 5 vertex normals.
		final List< MN > nodes = List.of(
				mn( 0,
						new double[] { 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1 },
						new long[] { 0, 1, 2, 0, 1, 3 },
						new double[] { 1, 0, 0, 0, 1, 0, 0, 0, 1, -1, -1, -1, 0, 0, 0 },
						new double[] { 0, 0, -1, 0, -1, 0, -1, 0, 0, 1, 1, 1 } ) );
		final Loaded loaded = writeAndLoad( dir, "shape.zarr", nodes, true, null, 3 );
		assertTrue( assertThrows( IllegalArgumentException.class, () -> GeffValidator.validateMesh( loaded.metadata(), loaded.properties() ) ).getMessage().contains( "same shape" ) );
	}

	@Test
	@DisplayName( "Non-finite normals throw" )
	void testNonFiniteNormals( @TempDir final Path dir ) throws IOException, GeffException
	{
		final List< MN > nodes = List.of(
				mn( 0,
						new double[] { 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1 },
						new long[] { 0, 1, 2, 0, 1, 3 },
						new double[] { 1, 0, 0, 0, 1, 0, 0, 0, 1, Double.NaN, 0, 0 },
						new double[] { 0, 0, -1, 0, -1, 0, -1, 0, 0, 1, 1, 1 } ) );
		final Loaded loaded = writeAndLoad( dir, "nan.zarr", nodes, true, null, 3 );
		assertTrue( assertThrows( IllegalArgumentException.class, () -> GeffValidator.validateMesh( loaded.metadata(), loaded.properties() ) ).getMessage().contains( "finite" ) );
	}

	@Test
	@DisplayName( "Non-finite vertices throw" )
	void testNonFiniteVertices( @TempDir final Path dir ) throws IOException, GeffException
	{
		final List< MN > nodes = List.of(
				mn( 0,
						new double[] { 0, 0, 0, 1, 0, 0, 0, 1, Double.POSITIVE_INFINITY },
						new long[] { 0, 1, 2 }, null, null ) );
		final Loaded loaded = writeAndLoad( dir, "inf.zarr", nodes, false, null, 3 );
		assertTrue( assertThrows( IllegalArgumentException.class, () -> GeffValidator.validateMesh( loaded.metadata(), loaded.properties() ) ).getMessage().contains( "finite" ) );
	}

	// ------------------------------------------------------------------------
	// Sphere
	// ------------------------------------------------------------------------

	/** A client object carrying the sphere property of one node; null = missing. */
	private static record SN( int id, Maybe.MaybeDouble radius )
	{}

	/**
	 * Writes a geff file with a sphere property and the given axes, and loads
	 * it back.
	 *
	 * @param axes
	 *            the axes to declare in the metadata, or {@code null} for
	 *            none.
	 */
	private Loaded writeAndLoadSphere( final Path dir, final String name, final List< SN > nodes,
			final List< GeffAxis > axes, final boolean varlength ) throws IOException, GeffException
	{
		final String path = dir.resolve( name ).toString();
		try (N5Writer n5 = IoUtils.createZarrWriter( path ))
		{
			final GeffPropertyWriter< SN > writer = new GeffPropertyWriter<>( nodes, ElementType.NODE )
					.id( ( java.util.function.ToLongFunction< SN > ) n -> n.id(), "<u8" );
			if ( varlength )
				writer.add( "radius", ( ToMaybeDoubleFunction< SN > ) n -> n.radius(), "<f8" );
			else
				writer.add( "radius", ( ToMaybeDoubleFunction< SN > ) n -> n.radius() );
			writer.write( n5, null, 0 );
		}

		final GeffMetadata metadata = new GeffMetadata( "1.3", false );
		if ( axes != null )
			metadata.setGeffAxes( axes );
		metadata.setNodePropsMetadata( Map.of( "radius", new PropMetadata( "radius", "float64", varlength, null, null, null ) ) );
		metadata.setSphere( "radius" );
		GeffMetadata.writeToZarr( metadata, path );

		try (N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			return new Loaded( GeffMetadata.readFromZarr( path ), IoUtils.loadProperties( n5, ElementType.NODE ) );
		}
	}

	@Test
	@DisplayName( "Valid sphere passes, missing radii are skipped" )
	void testValidSphere( @TempDir final Path dir ) throws IOException, GeffException
	{
		final List< SN > nodes = List.of(
				new SN( 0, new Maybe.MaybeDouble( 1.5 ) ),
				new SN( 1, new Maybe.MaybeDouble() ) );
		final Loaded loaded = writeAndLoadSphere( dir, "ok-sphere.zarr", nodes,
				List.of( GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER ) ), false );
		assertDoesNotThrow( () -> GeffValidator.validateSphere( loaded.metadata(), loaded.properties() ) );
	}

	@Test
	@DisplayName( "Negative sphere radius throws" )
	void testNegativeSphere( @TempDir final Path dir ) throws IOException, GeffException
	{
		final List< SN > nodes = List.of(
				new SN( 0, new Maybe.MaybeDouble( 1.0 ) ),
				new SN( 1, new Maybe.MaybeDouble( -2.0 ) ) );
		final Loaded loaded = writeAndLoadSphere( dir, "neg-sphere.zarr", nodes,
				List.of( GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER ) ), false );
		assertTrue( assertThrows( IllegalArgumentException.class, () -> GeffValidator.validateSphere( loaded.metadata(), loaded.properties() ) ).getMessage().contains( "non-negative" ) );
	}

	@Test
	@DisplayName( "A sphere property holding several values per node throws" )
	void testSphereWrongShape( @TempDir final Path dir ) throws IOException, GeffException
	{
		// A fixed-length property with 2 values per node: the full values
		// array is (N, 2), which geff-python rejects as non-1D.
		record FN( int id, double[] radii )
		{}
		final List< FN > nodes = List.of( new FN( 0, new double[] { 1, 2 } ) );
		final String path = dir.resolve( "shape-sphere.zarr" ).toString();
		try (N5Writer n5 = IoUtils.createZarrWriter( path ))
		{
			new GeffPropertyWriter<>( nodes, ElementType.NODE )
					.id( ( java.util.function.ToLongFunction< FN > ) n -> n.id(), "<u8" )
					.add( "radius", ( ToDoubleArrayFunction< FN > ) n -> n.radii(), 2 )
					.write( n5, null, 0 );
		}
		final GeffMetadata metadata = new GeffMetadata( "1.3", false );
		metadata.setNodePropsMetadata( Map.of( "radius", new PropMetadata( "radius", "float64", false, null, null, null ) ) );
		metadata.setSphere( "radius" );
		GeffMetadata.writeToZarr( metadata, path );
		try (N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			final Loaded loaded = new Loaded( GeffMetadata.readFromZarr( path ), IoUtils.loadProperties( n5, ElementType.NODE ) );
			assertTrue( assertThrows( IllegalArgumentException.class, () -> GeffValidator.validateSphere( loaded.metadata(), loaded.properties() ) ).getMessage().contains( "scalar" ) );
		}
	}

	// ------------------------------------------------------------------------
	// Polygon
	// ------------------------------------------------------------------------

	/** A client object carrying the polygon property of one node; null = missing. */
	private record PN( int id, double[] points )
	{}

	/**
	 * Writes a geff file with a polygon property and the given axes, and
	 * loads it back.
	 *
	 * @param axes
	 *            the axes to declare in the metadata, or {@code null} for
	 *            none.
	 * @param pointDims
	 *            the number of values per point, used for the on-disk dims
	 *            function (in numpy order: {n_points, pointDims}).
	 */
	private Loaded writeAndLoadPolygon( final Path dir, final String name, final List< PN > nodes,
			final List< GeffAxis > axes, final int pointDims ) throws IOException, GeffException
	{
		final String path = dir.resolve( name ).toString();
		try (N5Writer n5 = IoUtils.createZarrWriter( path ))
		{
			new GeffPropertyWriter<>( nodes, ElementType.NODE )
					.id( ( java.util.function.ToLongFunction< PN > ) n -> n.id(), "<u8" )
					.add( "outline", ( ToMaybeDoubleArrayFunction< PN > ) n -> n.points() == null ? new MaybeDoubleArray() : new MaybeDoubleArray( n.points() ),
							2, n -> new long[] { n.points() == null ? 0 : n.points().length / pointDims, pointDims } )
					.write( n5, null, 0 );
		}

		final GeffMetadata metadata = new GeffMetadata( "1.3", false );
		if ( axes != null )
			metadata.setGeffAxes( axes );
		metadata.setNodePropsMetadata( Map.of( "outline", new PropMetadata( "outline", "float64", true, null, null, null ) ) );
		metadata.setPolygon( "outline" );
		GeffMetadata.writeToZarr( metadata, path );

		try (N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			return new Loaded( GeffMetadata.readFromZarr( path ), IoUtils.loadProperties( n5, ElementType.NODE ) );
		}
	}

	private static List< GeffAxis > xyAxes()
	{
		return List.of(
				GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER ),
				GeffAxis.createSpaceAxis( "y", GeffAxis.UNIT_MICROMETER ) );
	}

	@Test
	@DisplayName( "Valid 2D polygon passes, missing entries are skipped" )
	void testValidPolygon( @TempDir final Path dir ) throws IOException, GeffException
	{
		// Square outline: 4 points of 2 coordinates.
		final List< PN > nodes = List.of(
				new PN( 0, new double[] { 0, 0, 1, 0, 1, 1, 0, 1 } ),
				new PN( 1, null ) );
		final Loaded loaded = writeAndLoadPolygon( dir, "ok-polygon.zarr", nodes, xyAxes(), 2 );
		assertDoesNotThrow( () -> GeffValidator.validatePolygon( loaded.metadata(), loaded.properties() ) );
	}

	@Test
	@DisplayName( "A polygon property without declared axes throws" )
	void testPolygonNoAxes( @TempDir final Path dir ) throws IOException, GeffException
	{
		final List< PN > nodes = List.of( new PN( 0, new double[] { 0, 0, 1, 0, 1, 1 } ) );
		final Loaded loaded = writeAndLoadPolygon( dir, "no-axes.zarr", nodes, null, 2 );
		assertTrue( assertThrows( IllegalArgumentException.class, () -> GeffValidator.validatePolygon( loaded.metadata(), loaded.properties() ) ).getMessage().contains( "space axes" ) );
	}

	@Test
	@DisplayName( "Polygon columns not matching the spatial axes throw" )
	void testPolygonColumnMismatch( @TempDir final Path dir ) throws IOException, GeffException
	{
		// 2 spatial axes declared, but 3D points.
		final List< PN > nodes = List.of( new PN( 0, new double[] { 0, 0, 0, 1, 0, 0, 1, 1, 0 } ) );
		final Loaded loaded = writeAndLoadPolygon( dir, "mismatch.zarr", nodes, xyAxes(), 3 );
		assertTrue( assertThrows( IllegalArgumentException.class, () -> GeffValidator.validatePolygon( loaded.metadata(), loaded.properties() ) ).getMessage().contains( "spatial dimensions" ) );
	}

	@Test
	@DisplayName( "Polygons with fewer than 3 points throw" )
	void testPolygonTooFewPoints( @TempDir final Path dir ) throws IOException, GeffException
	{
		final List< PN > nodes = List.of( new PN( 0, new double[] { 0, 0, 1, 0 } ) );
		final Loaded loaded = writeAndLoadPolygon( dir, "2points.zarr", nodes, xyAxes(), 2 );
		assertTrue( assertThrows( IllegalArgumentException.class, () -> GeffValidator.validatePolygon( loaded.metadata(), loaded.properties() ) ).getMessage().contains( "at least 3 points" ) );
	}

	@Test
	@DisplayName( "A 1D polygon property throws" )
	void testPolygon1D( @TempDir final Path dir ) throws IOException, GeffException
	{
		// Declared as 1D var-length: 5 scalar values, not points.
		final List< PN > nodes = List.of( new PN( 0, new double[] { 1, 2, 3, 4, 5 } ) );
		final String path = dir.resolve( "1d.zarr" ).toString();
		try (N5Writer n5 = IoUtils.createZarrWriter( path ))
		{
			new GeffPropertyWriter<>( nodes, ElementType.NODE )
					.id( ( java.util.function.ToLongFunction< PN > ) n -> n.id(), "<u8" )
					.add( "outline", ( ToMaybeDoubleArrayFunction< PN > ) n -> new MaybeDoubleArray( n.points() ) )
					.write( n5, null, 0 );
		}
		final GeffMetadata metadata = new GeffMetadata( "1.3", false );
		metadata.setGeffAxes( xyAxes() );
		metadata.setNodePropsMetadata( Map.of( "outline", new PropMetadata( "outline", "float64", true, null, null, null ) ) );
		metadata.setPolygon( "outline" );
		GeffMetadata.writeToZarr( metadata, path );
		try (N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			final Loaded loaded = new Loaded( GeffMetadata.readFromZarr( path ), IoUtils.loadProperties( n5, ElementType.NODE ) );
			assertTrue( assertThrows( IllegalArgumentException.class, () -> GeffValidator.validatePolygon( loaded.metadata(), loaded.properties() ) ).getMessage().contains( "2D array" ) );
		}
	}

	@Test
	@DisplayName( "Non-finite polygon points throw" )
	void testPolygonNonFinite( @TempDir final Path dir ) throws IOException, GeffException
	{
		final List< PN > nodes = List.of( new PN( 0, new double[] { 0, 0, 1, 0, 1, Double.NaN } ) );
		final Loaded loaded = writeAndLoadPolygon( dir, "nan-polygon.zarr", nodes, xyAxes(), 2 );
		assertTrue( assertThrows( IllegalArgumentException.class, () -> GeffValidator.validatePolygon( loaded.metadata(), loaded.properties() ) ).getMessage().contains( "finite" ) );
	}

	// ------------------------------------------------------------------------
	// Fixed-length mesh properties
	// ------------------------------------------------------------------------

	/**
	 * The mesh properties may be stored as fixed-length properties (same
	 * shape for all elements, e.g. a standardized mesh): their per-element
	 * view presents the same dim convention as the var-length one (columns
	 * first, vertices/triangles second), so the mesh checks apply unchanged.
	 * geff-python does not distinguish the two storage modes either.
	 */
	private Loaded writeAndLoadFixedLengthMesh( final Path dir, final String name, final long outOfBoundsIndex )
			throws IOException, GeffException
	{
		final int nE = 2, nV = 4, nT = 2;
		final String path = dir.resolve( name ).toString();

		// Write the ids with the writer, then hand-write the fixed-length
		// mesh datasets with zarr shapes (N, V, 3) and (N, T, 3), i.e.
		// imglib2 dims (3, V, N) and (3, T, N).
		record ID( int id )
		{}
		try (N5Writer n5 = IoUtils.createZarrWriter( path ))
		{
			new GeffPropertyWriter<>( List.of( new ID( 0 ), new ID( 1 ) ), ElementType.NODE )
					.id( ( java.util.function.ToLongFunction< ID > ) ID::id, "<u8" )
					.write( n5, null, 0 );
			final var verts = ArrayImgs.doubles( 3, nV, nE );
			for ( int e = 0; e < nE; e++ )
				for ( int v = 0; v < nV; v++ )
					for ( int c = 0; c < 3; c++ )
						verts.randomAccess().setPositionAndGet( c, v, e ).set( e * 100.0 + v * 10.0 + c );
			N5Utils.save( verts, n5, "nodes/props/mesh_vertices/values", new int[] { 3, nV, nE }, null );
			final var tris = ArrayImgs.longs( 3, nT, nE );
			for ( int e = 0; e < nE; e++ )
				for ( int t = 0; t < nT; t++ )
					for ( int c = 0; c < 3; c++ )
						tris.randomAccess().setPositionAndGet( c, t, e )
								.set( outOfBoundsIndex >= 0 && e == 1 && t == 1 && c == 0 ? outOfBoundsIndex : ( t + c ) % nV );
			N5Utils.save( tris, n5, "nodes/props/mesh_triangles/values", new int[] { 3, nT, nE }, null );
		}

		final GeffMetadata metadata = new GeffMetadata( "1.3", false );
		metadata.setGeffAxes( List.of(
				GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER ),
				GeffAxis.createSpaceAxis( "y", GeffAxis.UNIT_MICROMETER ),
				GeffAxis.createSpaceAxis( "z", GeffAxis.UNIT_MICROMETER ) ) );
		metadata.setNodePropsMetadata( Map.of(
				"mesh_vertices", new PropMetadata( "mesh_vertices", "float64", false, null, null, null ),
				"mesh_triangles", new PropMetadata( "mesh_triangles", "int64", false, null, null, null ) ) );
		metadata.setMesh( new MeshMetadata( "mesh_vertices", "mesh_triangles" ) );
		GeffMetadata.writeToZarr( metadata, path );

		try (N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			final GeffMetadata read = GeffMetadata.readFromZarr( path );
			final GeffProperties props = IoUtils.loadProperties( n5, ElementType.NODE );
			final GeffProperty< ? > verts = props.properties().get( "mesh_vertices" );
			assertFalse( verts.isVarlength(), "the vertices property must be loaded as fixed-length" );
			assertEquals( 3, verts.values().dimension( 0 ), "coordinate columns in dim 0" );
			assertEquals( nV, verts.values().dimension( 1 ), "vertices in dim 1" );
			return new Loaded( read, props );
		}
	}

	@Test
	@DisplayName( "A fixed-length mesh validates like a var-length one" )
	void testFixedLengthMeshValid( @TempDir final Path dir ) throws IOException, GeffException
	{
		final Loaded loaded = writeAndLoadFixedLengthMesh( dir, "fixed-ok.zarr", -1 );
		assertDoesNotThrow( () -> GeffValidator.validateMesh( loaded.metadata(), loaded.properties() ) );
	}

	@Test
	@DisplayName( "Fixed-length mesh violations are detected (out-of-bounds index)" )
	void testFixedLengthMeshOutOfBounds( @TempDir final Path dir ) throws IOException, GeffException
	{
		// Element 1, triangle 1, index 0 holds the out-of-bounds index 9.
		final Loaded loaded = writeAndLoadFixedLengthMesh( dir, "fixed-bad.zarr", 9 );
		assertTrue( assertThrows( IllegalArgumentException.class, () -> GeffValidator.validateMesh( loaded.metadata(), loaded.properties() ) ).getMessage().contains( "[0, 4)" ) );
	}
}
