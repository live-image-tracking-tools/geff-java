/*-
 * #%L
 * geff-java
 * %%
 * Copyright (C) 2025 - 2026 Ko Sugawara
 * %%
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 * 
 * 1. Redistributions of source code must retain the above copyright notice,
 *    this list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 * 
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 * #L%
 */
package org.litt.geff.validate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import org.litt.geff.io.PropertyReader;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.ElementIndex;
import org.litt.geff.props.FixedLengthProperty;
import org.litt.geff.props.FunctionTypes.ToDoubleArrayFunction;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.GeffProperty;

import net.imglib2.img.array.ArrayImgs;
import net.imglib2.type.numeric.integer.LongType;

/**
 * Tests for {@link GeffValidator}: a valid graph yields an empty report, and
 * each violation (shape rules, index bounds, degenerate triangles, non-finite
 * values, missing-mask mismatches, axis names, dangling edge ids) is reported
 * with a clear message under its check name.
 */
public class GeffValidatorTest
{

	// ------------------------------------------------------------------------
	// Assertion helpers

	private static void assertValid( final GeffValidationReport report )
	{
		assertTrue( report.isValid(), () -> "Expected a valid report, got:\n" + report );
	}

	private static void assertHasError( final GeffValidationReport report, final String check, final String fragment )
	{
		final boolean found = report.errors().stream()
				.anyMatch( e -> e.check().equals( check ) && e.message().contains( fragment ) );
		assertTrue( found, () -> "No " + check + " error containing \"" + fragment + "\" in:\n" + report );
	}

	// ------------------------------------------------------------------------
	// Mesh

	/**
	 * A client object carrying the mesh properties of one node. A {@code null}
	 * array means the property is missing for this node. The shapes are derived
	 * from the array lengths as {@code {length/3, 3}} unless given explicitly.
	 * The node also carries x, y, z position properties, so that the declared
	 * axes name existing node properties.
	 */
	private static record MN( int id, double x, double y, double z,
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
		return new MN( id, id, id, id, verts, vshape, tris, tshape, vnorm, vnshape, tnorm, tnshape );
	}

	private static MN mn( final int id, final double[] verts, final long[] vshape, final long[] tris, final long[] tshape,
			final double[] vnorm, final double[] tnorm )
	{
		final long[] vnshape = vnorm == null ? null : new long[] { vnorm.length / 3, 3 };
		final long[] tnshape = tnorm == null ? null : new long[] { tnorm.length / 3, 3 };
		return new MN( id, id, id, id, verts, vshape, tris, tshape, vnorm, vnshape, tnorm, tnshape );
	}

	private static record Loaded( GeffMetadata metadata, GeffProperties properties )
	{}

	private static final int D = 3;

	// Plain nullable array accessors: a null array means the property is
	// missing for that node.
	private static final ToDoubleArrayFunction< MN > vertsFn = MN::verts;

	private static final ToDoubleArrayFunction< MN > vnormFn = MN::vnorm;

	private static final ToDoubleArrayFunction< MN > tnormFn = MN::tnorm;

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
	private static Map< String, PropMetadata > meshPropsMetadata( final boolean withNormals, final int numSpaceAxes )
	{
		final Map< String, PropMetadata > props = new java.util.LinkedHashMap<>();
		props.put( "x", new PropMetadata( "x", "float64", false, null, null, null ) );
		props.put( "y", new PropMetadata( "y", "float64", false, null, null, null ) );
		if ( numSpaceAxes == 3 )
			props.put( "z", new PropMetadata( "z", "float64", false, null, null, null ) );
		props.put( "mesh_vertices", new PropMetadata( "mesh_vertices", "float64", true, null, null, null ) );
		props.put( "mesh_triangles", new PropMetadata( "mesh_triangles", "int64", true, null, null, null ) );
		if ( withNormals )
		{
			props.put( "mesh_vertex_normals", new PropMetadata( "mesh_vertex_normals", "float64", true, null, null, null ) );
			props.put( "mesh_triangle_normals", new PropMetadata( "mesh_triangle_normals", "float64", true, null, null, null ) );
		}
		return props;
	}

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
					.add( "x", MN::x )
					.add( "y", MN::y )
					.add( "mesh_vertices", vertsFn, 2, n -> n.vshape() == null ? new long[] { 0, D } : n.vshape() )
					.add( "mesh_triangles", MN::tris, 2, n -> n.tshape() == null ? new long[] { 0, D } : n.tshape(), "<i8" );
			if ( numSpaceAxes == 3 )
				writer.add( "z", MN::z );
			if ( withNormals )
				writer
						.add( "mesh_vertex_normals", vnormFn, 2, n -> n.vnshape() == null ? new long[] { 0, D } : n.vnshape() )
						.add( "mesh_triangle_normals", tnormFn, 2, n -> n.tnshape() == null ? new long[] { 0, D } : n.tnshape() );
			writer.write( n5, null, 0 );
		}

		final Map< String, PropMetadata > propsMetadata = meshPropsMetadata( withNormals, numSpaceAxes );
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
			return new Loaded( GeffMetadata.readFromZarr( path ), PropertyReader.loadProperties( n5, ElementType.NODE ) );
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
		assertValid( GeffValidator.validate( loaded.metadata(), loaded.properties() ) );

		// Without normals, and with an explicit vertex_axes order (the
		// validator must not depend on it).
		final List< MN > nodes2 = List.of( mn( 0, verts, tris, null, null ) );
		final Loaded loaded2 = writeAndLoad( dir, "ok-no-normals.zarr", nodes2, false, List.of( "z", "y", "x" ), 3 );
		assertValid( GeffValidator.validate( loaded2.metadata(), loaded2.properties() ) );
	}

	@Test
	@DisplayName( "Fewer than 3 spatial axes is reported" )
	void testNotThreeSpaceAxes( @TempDir final Path dir ) throws IOException, GeffException
	{
		final List< MN > nodes = List.of(
				mn( 0, new double[] { 0, 0, 0, 1, 0, 0, 0, 1, 0 }, new long[] { 0, 1, 2 }, null, null ) );
		final Loaded loaded = writeAndLoad( dir, "2d.zarr", nodes, false, null, 2 );
		assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "mesh", "exactly 3 space axes" );
	}

	@Test
	@DisplayName( "A mesh property missing from the loaded properties is reported" )
	void testMissingProperty( @TempDir final Path dir ) throws IOException, GeffException
	{
		final List< MN > nodes = List.of(
				mn( 0, new double[] { 0, 0, 0, 1, 0, 0, 0, 1, 0 }, new long[] { 0, 1, 2 }, null, null ) );
		final Loaded loaded = writeAndLoad( dir, "missing.zarr", nodes, false, null, 3 );
		// The metadata references mesh_triangles, but the properties were
		// loaded without it (a partial load is allowed by loadProperties).
		loaded.properties().properties().remove( "mesh_triangles" );
		assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "mesh", "mesh_triangles" );
	}

	@Test
	@DisplayName( "Triangles present where vertices are missing is reported" )
	void testMissingMaskMismatch( @TempDir final Path dir ) throws IOException, GeffException
	{
		// Node 0: vertices missing, triangles present.
		final List< MN > nodes = List.of(
				mn( 0, null, new long[] { 0, 1, 2 }, null, null ) );
		final Loaded loaded = writeAndLoad( dir, "mask.zarr", nodes, false, null, 3 );
		assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "mesh", "triangles" );
	}

	@Test
	@DisplayName( "Fewer than 3 vertices is reported" )
	void testTooFewVertices( @TempDir final Path dir ) throws IOException, GeffException
	{
		final List< MN > nodes = List.of(
				mn( 0, new double[] { 0, 0, 0, 1, 0, 0 }, new long[] { 0, 1 }, null, null ) );
		final Loaded loaded = writeAndLoad( dir, "2verts.zarr", nodes, false, null, 3 );
		assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "mesh", "at least 3 vertices" );
	}

	@Test
	@DisplayName( "Vertices with the wrong column count are reported" )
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
		assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "mesh", "3 columns" );
	}

	@Test
	@DisplayName( "Zero triangles are reported" )
	void testZeroTriangles( @TempDir final Path dir ) throws IOException, GeffException
	{
		final List< MN > nodes = List.of( mn( 0, new double[] { 0, 0, 0, 1, 0, 0, 0, 1, 0 }, new long[] {}, null, null ) );
		final Loaded loaded = writeAndLoad( dir, "notris.zarr", nodes, false, null, 3 );
		assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "mesh", "at least 1 triangle" );
	}

	@Test
	@DisplayName( "Out-of-bounds triangle indices are reported" )
	void testOutOfBoundsIndex( @TempDir final Path dir ) throws IOException, GeffException
	{
		// 3 vertices, but a triangle referencing vertex 5.
		final List< MN > nodes = List.of( mn( 0, new double[] { 0, 0, 0, 1, 0, 0, 0, 1, 0 }, new long[] { 0, 1, 5 }, null, null ) );
		final Loaded loaded = writeAndLoad( dir, "oob.zarr", nodes, false, null, 3 );
		assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "mesh", "[0, 3)" );
	}

	@Test
	@DisplayName( "Negative triangle indices are reported" )
	void testNegativeIndex( @TempDir final Path dir ) throws IOException, GeffException
	{
		// 3 vertices, but a triangle referencing vertex -1. The triangles are
		// stored with the signed int64 dtype the mesh specification mandates,
		// so a corrupt file can hold negative indices.
		final List< MN > nodes = List.of( mn( 0, new double[] { 0, 0, 0, 1, 0, 0, 0, 1, 0 }, new long[] { 0, -1, 2 }, null, null ) );
		final Loaded loaded = writeAndLoad( dir, "negative.zarr", nodes, false, null, 3 );
		assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "mesh", "[0, 3)" );
	}

	@Test
	@DisplayName( "Degenerate triangles are reported" )
	void testDegenerateTriangle( @TempDir final Path dir ) throws IOException, GeffException
	{
		// 4 vertices, one triangle with a repeated index.
		final List< MN > nodes = List.of(
				mn( 0,
						new double[] { 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1 },
						new long[] { 0, 0, 1, 0, 1, 2 }, null, null ) );
		final Loaded loaded = writeAndLoad( dir, "degenerate.zarr", nodes, false, null, 3 );
		assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "mesh", "distinct" );
	}

	@Test
	@DisplayName( "Vertex normals with a different shape than vertices are reported" )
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
		assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "mesh", "same shape" );
	}

	@Test
	@DisplayName( "Non-finite normals are reported" )
	void testNonFiniteNormals( @TempDir final Path dir ) throws IOException, GeffException
	{
		final List< MN > nodes = List.of(
				mn( 0,
						new double[] { 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1 },
						new long[] { 0, 1, 2, 0, 1, 3 },
						new double[] { 1, 0, 0, 0, 1, 0, 0, 0, 1, Double.NaN, 0, 0 },
						new double[] { 0, 0, -1, 0, -1, 0, -1, 0, 0, 1, 1, 1 } ) );
		final Loaded loaded = writeAndLoad( dir, "nan.zarr", nodes, true, null, 3 );
		assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "mesh", "finite" );
	}

	@Test
	@DisplayName( "Non-finite vertices are reported" )
	void testNonFiniteVertices( @TempDir final Path dir ) throws IOException, GeffException
	{
		final List< MN > nodes = List.of(
				mn( 0,
						new double[] { 0, 0, 0, 1, 0, 0, 0, 1, Double.POSITIVE_INFINITY },
						new long[] { 0, 1, 2 }, null, null ) );
		final Loaded loaded = writeAndLoad( dir, "inf.zarr", nodes, false, null, 3 );
		assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "mesh", "finite" );
	}

	// ------------------------------------------------------------------------
	// Sphere

	/** A client object carrying the sphere property of one node; null = missing. */
	private static record SN( int id, double x, Double radius )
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
					.id( ( java.util.function.ToLongFunction< SN > ) n -> n.id(), "<u8" )
					.add( "x", SN::x );
			if ( varlength )
				writer.add( "radius", SN::radius, "<f8" );
			else
				writer.add( "radius", SN::radius );
			writer.write( n5, null, 0 );
		}

		final GeffMetadata metadata = new GeffMetadata( "1.3", false );
		if ( axes != null )
			metadata.setGeffAxes( axes );
		metadata.setNodePropsMetadata( Map.of(
				"x", new PropMetadata( "x", "float64", false, null, null, null ),
				"radius", new PropMetadata( "radius", "float64", varlength, null, null, null ) ) );
		metadata.setSphere( "radius" );
		GeffMetadata.writeToZarr( metadata, path );

		try (N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			return new Loaded( GeffMetadata.readFromZarr( path ), PropertyReader.loadProperties( n5, ElementType.NODE ) );
		}
	}

	@Test
	@DisplayName( "Valid sphere passes, missing radii are skipped" )
	void testValidSphere( @TempDir final Path dir ) throws IOException, GeffException
	{
		final List< SN > nodes = List.of(
				new SN( 0, 0., 1.5 ),
				new SN( 1, 1., null ) );
		final Loaded loaded = writeAndLoadSphere( dir, "ok-sphere.zarr", nodes,
				List.of( GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER ) ), false );
		assertValid( GeffValidator.validate( loaded.metadata(), loaded.properties() ) );
	}

	@Test
	@DisplayName( "Negative sphere radius is reported" )
	void testNegativeSphere( @TempDir final Path dir ) throws IOException, GeffException
	{
		final List< SN > nodes = List.of(
				new SN( 0, 0., 1.0 ),
				new SN( 1, 1., -2.0 ) );
		final Loaded loaded = writeAndLoadSphere( dir, "neg-sphere.zarr", nodes,
				List.of( GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER ) ), false );
		assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "sphere", "non-negative" );
	}

	@Test
	@DisplayName( "A sphere property holding several values per node is reported" )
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
			final Loaded loaded = new Loaded( GeffMetadata.readFromZarr( path ), PropertyReader.loadProperties( n5, ElementType.NODE ) );
			assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "sphere", "scalar" );
		}
	}

	// ------------------------------------------------------------------------
	// Ellipsoid

	/**
	 * A client object carrying the ellipsoid covariance property of one node;
	 * a {@code null} array means the property is missing for this node. The
	 * covariance is given as a flat array in numpy order (d rows of d values).
	 */
	private static record EN( int id, double x, double y, double z, double[] cov )
	{}

	private static List< GeffAxis > xyzAxes()
	{
		return List.of(
				GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER ),
				GeffAxis.createSpaceAxis( "y", GeffAxis.UNIT_MICROMETER ),
				GeffAxis.createSpaceAxis( "z", GeffAxis.UNIT_MICROMETER ) );
	}

	private Loaded writeAndLoadEllipsoid( final Path dir, final String name, final List< EN > nodes,
			final List< GeffAxis > axes, final long[] covDims ) throws IOException, GeffException
	{
		final String path = dir.resolve( name ).toString();
		try (N5Writer n5 = IoUtils.createZarrWriter( path ))
		{
			new GeffPropertyWriter<>( nodes, ElementType.NODE )
					.id( ( java.util.function.ToLongFunction< EN > ) n -> n.id(), "<u8" )
					.add( "x", EN::x )
					.add( "y", EN::y )
					.add( "z", EN::z )
					.add( "covariance", EN::cov, 2, n -> covDims( n, covDims ) )
					.write( n5, null, 0 );
		}

		final GeffMetadata metadata = new GeffMetadata( "1.3", false );
		metadata.setGeffAxes( axes );
		metadata.setNodePropsMetadata( Map.of(
				"x", new PropMetadata( "x", "float64", false, null, null, null ),
				"y", new PropMetadata( "y", "float64", false, null, null, null ),
				"z", new PropMetadata( "z", "float64", false, null, null, null ),
				"covariance", new PropMetadata( "covariance", "float64", true, null, null, null ) ) );
		metadata.setEllipsoid( "covariance" );
		GeffMetadata.writeToZarr( metadata, path );

		try (N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			return new Loaded( GeffMetadata.readFromZarr( path ), PropertyReader.loadProperties( n5, ElementType.NODE ) );
		}
	}

	private static long[] covDims( final EN n, final long[] dims )
	{
		return n.cov() == null ? new long[] { 0, dims[ 1 ] } : dims;
	}

	@Test
	@DisplayName( "Valid 3D ellipsoids pass, missing entries are skipped" )
	void testValidEllipsoid( @TempDir final Path dir ) throws IOException, GeffException
	{
		// Diagonal covariance: symmetric, positive-definite.
		final double[] cov = { 1, 0, 0, 0, 2, 0, 0, 0, 3 };
		final List< EN > nodes = List.of(
				new EN( 0, 0., 0., 0., cov ),
				new EN( 1, 1., 1., 1., null ) );
		final Loaded loaded = writeAndLoadEllipsoid( dir, "ok-ellipsoid.zarr", nodes, xyzAxes(), new long[] { 3, 3 } );
		assertValid( GeffValidator.validate( loaded.metadata(), loaded.properties() ) );
	}

	@Test
	@DisplayName( "A non-square covariance matrix is reported" )
	void testEllipsoidNotSquare( @TempDir final Path dir ) throws IOException, GeffException
	{
		final double[] cov = new double[ 12 ]; // 3 x 4
		final List< EN > nodes = List.of( new EN( 0, 0., 0., 0., cov ) );
		final Loaded loaded = writeAndLoadEllipsoid( dir, "nonsquare.zarr", nodes, xyzAxes(), new long[] { 3, 4 } );
		assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "ellipsoid", "must be equal" );
	}

	@Test
	@DisplayName( "A covariance matrix of the wrong size for the spatial axes is reported" )
	void testEllipsoidWrongSize( @TempDir final Path dir ) throws IOException, GeffException
	{
		// 3x3 matrices in a graph declaring only 2 spatial axes.
		final double[] cov = { 1, 0, 0, 0, 2, 0, 0, 0, 3 };
		final List< EN > nodes = List.of( new EN( 0, 0., 0., 0., cov ) );
		final Loaded loaded = writeAndLoadEllipsoid( dir, "wrongsize.zarr", nodes,
				List.of(
						GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER ),
						GeffAxis.createSpaceAxis( "y", GeffAxis.UNIT_MICROMETER ) ),
				new long[] { 3, 3 } );
		assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "ellipsoid", "must equal the spatial dim" );
	}

	@Test
	@DisplayName( "A non-symmetric covariance matrix is reported" )
	void testEllipsoidNotSymmetric( @TempDir final Path dir ) throws IOException, GeffException
	{
		final double[] cov = { 1, 0, 0, 1, 1, 0, 0, 0, 1 }; // a[0][1]=0, a[1][0]=1
		final List< EN > nodes = List.of( new EN( 0, 0., 0., 0., cov ) );
		final Loaded loaded = writeAndLoadEllipsoid( dir, "nonsym.zarr", nodes, xyzAxes(), new long[] { 3, 3 } );
		assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "ellipsoid", "symmetric" );
	}

	@Test
	@DisplayName( "A non positive-definite covariance matrix is reported" )
	void testEllipsoidNotPosDef( @TempDir final Path dir ) throws IOException, GeffException
	{
		// All-ones matrix: symmetric, but singular (eigenvalues 3, 0, 0).
		final double[] cov = new double[ 9 ];
		java.util.Arrays.fill( cov, 1. );
		final List< EN > nodes = List.of( new EN( 0, 0., 0., 0., cov ) );
		final Loaded loaded = writeAndLoadEllipsoid( dir, "singular.zarr", nodes, xyzAxes(), new long[] { 3, 3 } );
		assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "ellipsoid", "positive-definite" );
	}

	@Test
	@DisplayName( "A non-finite covariance matrix is reported" )
	void testEllipsoidNonFinite( @TempDir final Path dir ) throws IOException, GeffException
	{
		final double[] cov = new double[ 9 ];
		cov[ 4 ] = Double.NaN;
		final List< EN > nodes = List.of( new EN( 0, 0., 0., 0., cov ) );
		final Loaded loaded = writeAndLoadEllipsoid( dir, "nan-ellipsoid.zarr", nodes, xyzAxes(), new long[] { 3, 3 } );
		assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "ellipsoid", "finite" );
	}

	// ------------------------------------------------------------------------
	// Polygon

	/** A client object carrying the polygon property of one node; null = missing. */
	private record PN( int id, double x, double y, double[] points )
	{}

	private static List< GeffAxis > xyAxes()
	{
		return List.of(
				GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER ),
				GeffAxis.createSpaceAxis( "y", GeffAxis.UNIT_MICROMETER ) );
	}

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
					.add( "x", PN::x )
					.add( "y", PN::y )
					.add( "outline", ( ToDoubleArrayFunction< PN > ) n -> n.points(),
							2, n -> new long[] { n.points() == null ? 0 : n.points().length / pointDims, pointDims } )
					.write( n5, null, 0 );
		}

		final GeffMetadata metadata = new GeffMetadata( "1.3", false );
		if ( axes != null )
			metadata.setGeffAxes( axes );
		metadata.setNodePropsMetadata( Map.of(
				"x", new PropMetadata( "x", "float64", false, null, null, null ),
				"y", new PropMetadata( "y", "float64", false, null, null, null ),
				"outline", new PropMetadata( "outline", "float64", true, null, null, null ) ) );
		metadata.setPolygon( "outline" );
		GeffMetadata.writeToZarr( metadata, path );

		try (N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			return new Loaded( GeffMetadata.readFromZarr( path ), PropertyReader.loadProperties( n5, ElementType.NODE ) );
		}
	}

	@Test
	@DisplayName( "Valid 2D polygon passes, missing entries are skipped" )
	void testValidPolygon( @TempDir final Path dir ) throws IOException, GeffException
	{
		// Square outline: 4 points of 2 coordinates.
		final List< PN > nodes = List.of(
				new PN( 0, 0., 0., new double[] { 0, 0, 1, 0, 1, 1, 0, 1 } ),
				new PN( 1, 1., 1., null ) );
		final Loaded loaded = writeAndLoadPolygon( dir, "ok-polygon.zarr", nodes, xyAxes(), 2 );
		assertValid( GeffValidator.validate( loaded.metadata(), loaded.properties() ) );
	}

	@Test
	@DisplayName( "A polygon property without declared axes is reported" )
	void testPolygonNoAxes( @TempDir final Path dir ) throws IOException, GeffException
	{
		final List< PN > nodes = List.of( new PN( 0, 0., 0., new double[] { 0, 0, 1, 0, 1, 1 } ) );
		final Loaded loaded = writeAndLoadPolygon( dir, "no-axes.zarr", nodes, null, 2 );
		assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "polygon", "space axes" );
	}

	@Test
	@DisplayName( "Polygon columns not matching the spatial axes are reported" )
	void testPolygonColumnMismatch( @TempDir final Path dir ) throws IOException, GeffException
	{
		// 2 spatial axes declared, but 3D points.
		final List< PN > nodes = List.of( new PN( 0, 0., 0., new double[] { 0, 0, 0, 1, 0, 0, 1, 1, 0 } ) );
		final Loaded loaded = writeAndLoadPolygon( dir, "mismatch.zarr", nodes, xyAxes(), 3 );
		assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "polygon", "spatial dimensions" );
	}

	@Test
	@DisplayName( "Polygons with fewer than 3 points are reported" )
	void testPolygonTooFewPoints( @TempDir final Path dir ) throws IOException, GeffException
	{
		final List< PN > nodes = List.of( new PN( 0, 0., 0., new double[] { 0, 0, 1, 0 } ) );
		final Loaded loaded = writeAndLoadPolygon( dir, "2points.zarr", nodes, xyAxes(), 2 );
		assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "polygon", "at least 3 points" );
	}

	@Test
	@DisplayName( "A 1D polygon property is reported" )
	void testPolygon1D( @TempDir final Path dir ) throws IOException, GeffException
	{
		// Declared as 1D var-length: 5 scalar values, not points.
		final List< PN > nodes = List.of( new PN( 0, 0., 0., new double[] { 1, 2, 3, 4, 5 } ) );
		final String path = dir.resolve( "1d.zarr" ).toString();
		try (N5Writer n5 = IoUtils.createZarrWriter( path ))
		{
			new GeffPropertyWriter<>( nodes, ElementType.NODE )
					.id( ( java.util.function.ToLongFunction< PN > ) n -> n.id(), "<u8" )
					.add( "x", PN::x )
					.add( "y", PN::y )
					.add( "outline", ( ToDoubleArrayFunction< PN > ) n -> n.points() )
					.write( n5, null, 0 );
		}
		final GeffMetadata metadata = new GeffMetadata( "1.3", false );
		metadata.setGeffAxes( xyAxes() );
		metadata.setNodePropsMetadata( Map.of(
				"x", new PropMetadata( "x", "float64", false, null, null, null ),
				"y", new PropMetadata( "y", "float64", false, null, null, null ),
				"outline", new PropMetadata( "outline", "float64", true, null, null, null ) ) );
		metadata.setPolygon( "outline" );
		GeffMetadata.writeToZarr( metadata, path );
		try (N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			final Loaded loaded = new Loaded( GeffMetadata.readFromZarr( path ), PropertyReader.loadProperties( n5, ElementType.NODE ) );
			assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "polygon", "2D array" );
		}
	}

	@Test
	@DisplayName( "Non-finite polygon points are reported" )
	void testPolygonNonFinite( @TempDir final Path dir ) throws IOException, GeffException
	{
		final List< PN > nodes = List.of( new PN( 0, 0., 0., new double[] { 0, 0, 1, 0, 1, Double.NaN } ) );
		final Loaded loaded = writeAndLoadPolygon( dir, "nan-polygon.zarr", nodes, xyAxes(), 2 );
		assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "polygon", "finite" );
	}

	// ------------------------------------------------------------------------
	// Metadata-vs-data: axes

	@Test
	@DisplayName( "The file-level entry point validates a whole container" )
	void testValidateN5Reader( @TempDir final Path dir ) throws IOException, GeffException
	{
		final List< SN > nodes = List.of(
				new SN( 0, 0., 1.5 ),
				new SN( 1, 1., null ) );
		final String path = dir.resolve( "container.zarr" ).toString();
		writeAndLoadSphere( dir, "container.zarr", nodes,
				List.of( GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER ) ), false );
		try (N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			assertValid( GeffValidator.validate( n5 ) );
		}
	}

	@Test
	@DisplayName( "An axis name that is not a node property is reported" )
	void testAxisNotAProperty( @TempDir final Path dir ) throws IOException, GeffException
	{
		// A sphere container declaring a y axis, but with no y property.
		final List< SN > nodes = List.of( new SN( 0, 0., 1. ) );
		final Loaded loaded = writeAndLoadSphere( dir, "bad-axis.zarr", nodes,
				List.of(
						GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER ),
						GeffAxis.createSpaceAxis( "y", GeffAxis.UNIT_MICROMETER ) ),
				false );
		assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "axes", "y" );
	}

	// ------------------------------------------------------------------------
	// Structure

	/**
	 * Builds in-memory node and edge properties to exercise the structural
	 * checks without touching disk. Node ids are scalars; edge ids are pairs
	 * [source, target].
	 */
	private static GeffProperties inMemoryNodes( final long... ids )
	{
		final ElementIndex index = new ElementIndex();
		// imglib2 dims (N,): one scalar id per node.
		final var img = ArrayImgs.longs( new long[] { ids.length } );
		for ( int i = 0; i < ids.length; i++ )
			img.randomAccess().setPositionAndGet( i ).set( ids[ i ] );
		final FixedLengthProperty< LongType > id = new FixedLengthProperty<>( "id", img, null, index );
		return new GeffProperties( ElementType.NODE, id, List.of() );
	}

	private static GeffProperties inMemoryEdges( final long... sourceTargetPairs )
	{
		final ElementIndex index = new ElementIndex();
		// imglib2 dims (2, E): each element is a pair, E elements.
		final var img = ArrayImgs.longs( new long[] { 2, sourceTargetPairs.length / 2 } );
		for ( int e = 0; e < sourceTargetPairs.length / 2; e++ )
		{
			img.randomAccess().setPositionAndGet( 0, e ).set( sourceTargetPairs[ 2 * e ] );
			img.randomAccess().setPositionAndGet( 1, e ).set( sourceTargetPairs[ 2 * e + 1 ] );
		}
		final FixedLengthProperty< LongType > id = new FixedLengthProperty<>( "id", img, null, index );
		return new GeffProperties( ElementType.EDGE, id, List.of() );
	}

	@Test
	@DisplayName( "Edges referencing declared node ids pass" )
	void testValidStructure()
	{
		final GeffMetadata metadata = new GeffMetadata( "1.3", true );
		final GeffProperties nodes = inMemoryNodes( 0, 1, 2 );
		final GeffProperties edges = inMemoryEdges( 0, 1, 1, 2 );
		assertValid( GeffValidator.validate( metadata, nodes, edges ) );
	}

	@Test
	@DisplayName( "Dangling edge ids are reported" )
	void testDanglingEdgeIds()
	{
		final GeffMetadata metadata = new GeffMetadata( "1.3", true );
		final GeffProperties nodes = inMemoryNodes( 0, 1, 2 );
		// Edge 0 -> 5: 5 is not a declared node id.
		final GeffProperties edges = inMemoryEdges( 0, 5 );
		final GeffValidationReport report = GeffValidator.validate( metadata, nodes, edges );
		assertHasError( report, "structure", "does not reference" );
		// The offending edge is element 0; the dangling id 5 appears in the message.
		assertEquals( 0, report.errors().stream()
				.filter( e -> e.check().equals( "structure" ) ).findFirst().get().elementIndex() );
	}

	@Test
	@DisplayName( "Edge ids that are not pairs are reported" )
	void testEdgeIdsNotPairs()
	{
		final GeffMetadata metadata = new GeffMetadata( "1.3", true );
		final GeffProperties nodes = inMemoryNodes( 0, 1, 2 );
		// Single values per edge: not [source, target] pairs.
		final ElementIndex index = new ElementIndex();
		final FixedLengthProperty< LongType > id = new FixedLengthProperty<>( "id", ArrayImgs.longs( new long[] { 3 } ), null, index );
		final GeffProperties edges = new GeffProperties( ElementType.EDGE, id, List.of() );
		assertHasError( GeffValidator.validate( metadata, nodes, edges ), "structure", "pairs" );
	}

	// ------------------------------------------------------------------------
	// Fixed-length mesh properties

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

		// Write the ids and the x/y/z positions with the writer, then
		// hand-write the fixed-length mesh datasets with zarr shapes
		// (N, V, 3) and (N, T, 3), i.e. imglib2 dims (3, V, N) and (3, T, N).
		record ID( int id, double x, double y, double z )
		{}
		try (N5Writer n5 = IoUtils.createZarrWriter( path ))
		{
			new GeffPropertyWriter<>( List.of( new ID( 0, 0, 0, 0 ), new ID( 1, 1, 1, 1 ) ), ElementType.NODE )
					.id( ( java.util.function.ToLongFunction< ID > ) ID::id, "<u8" )
					.add( "x", ID::x )
					.add( "y", ID::y )
					.add( "z", ID::z )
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
		metadata.setGeffAxes( xyzAxes() );
		metadata.setNodePropsMetadata( Map.of(
				"x", new PropMetadata( "x", "float64", false, null, null, null ),
				"y", new PropMetadata( "y", "float64", false, null, null, null ),
				"z", new PropMetadata( "z", "float64", false, null, null, null ),
				"mesh_vertices", new PropMetadata( "mesh_vertices", "float64", false, null, null, null ),
				"mesh_triangles", new PropMetadata( "mesh_triangles", "int64", false, null, null, null ) ) );
		metadata.setMesh( new MeshMetadata( "mesh_vertices", "mesh_triangles" ) );
		GeffMetadata.writeToZarr( metadata, path );

		try (N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			final GeffMetadata read = GeffMetadata.readFromZarr( path );
			final GeffProperties props = PropertyReader.loadProperties( n5, ElementType.NODE );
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
		assertValid( GeffValidator.validate( loaded.metadata(), loaded.properties() ) );
	}

	@Test
	@DisplayName( "Fixed-length mesh violations are detected (out-of-bounds index)" )
	void testFixedLengthMeshOutOfBounds( @TempDir final Path dir ) throws IOException, GeffException
	{
		// Element 1, triangle 1, index 0 holds the out-of-bounds index 9.
		final Loaded loaded = writeAndLoadFixedLengthMesh( dir, "fixed-bad.zarr", 9 );
		assertHasError( GeffValidator.validate( loaded.metadata(), loaded.properties() ), "mesh", "[0, 4)" );
	}
}
