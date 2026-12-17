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
package org.litt.geff.io;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.janelia.saalfeldlab.n5.N5Reader;
import org.janelia.saalfeldlab.n5.N5Writer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.litt.geff.GeffAxis;
import org.litt.geff.GeffMetadata;
import org.litt.geff.MeshMetadata;
import org.litt.geff.PropMetadata;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.FunctionTypes.ToDoubleArrayFunction;
import org.litt.geff.props.FunctionTypes.ToFloatArrayFunction;
import org.litt.geff.props.FunctionTypes.ToLongArrayFunction;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.validate.GeffValidationException;
import org.litt.geff.validate.GeffValidator;

import net.imglib2.RandomAccessibleInterval;
import net.imglib2.type.numeric.integer.LongType;
import net.imglib2.type.numeric.real.FloatType;

/**
 * Tests for the {@link GeffPropertyWriter#addMesh} facade: it registers the
 * mesh properties with the spec-defined shapes and dtypes, produces the
 * matching {@link MeshMetadata}, and validates the mesh data before writing.
 */
public class GeffPropertyWriterMeshTest
{

	/** Tetrahedron: 4 vertices, 4 triangles. */
	private static final float[] TETRA_VERTS = { 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1 };
	private static final long[] TETRA_TRIS = { 0, 1, 2, 0, 1, 3, 0, 2, 3, 1, 2, 3 };
	private static final float[] TETRA_VNORMS = { 1, 0, 0, 0, 1, 0, 0, 0, 1, -1, -1, -1 };

	/** A client object carrying the mesh of one node; null accessor results are missing. */
	record MN( int id, float[] verts, long[] tris, float[] vnorms, float[] tnorms )
	{}

	private static final ToFloatArrayFunction< MN > vertsFn = MN::verts;
	private static final ToLongArrayFunction< MN > trisFn = MN::tris;
	private static final ToFloatArrayFunction< MN > vnormsFn = MN::vnorms;
	private static final ToFloatArrayFunction< MN > tnormsFn = MN::tnorms;

	/**
	 * Writes a mesh with the float + vertex-normals variant, checks the
	 * on-disk layout and dtypes, round-trips the metadata and the data, and
	 * validates.
	 */
	@Test
	@DisplayName( "addMesh writes spec-shaped properties and validates them" )
	void testAddMeshWritesAndValidates( @TempDir final Path dir ) throws IOException, org.litt.geff.GeffException
	{
		final List< MN > nodes = List.of(
				new MN( 0, TETRA_VERTS, TETRA_TRIS, TETRA_VNORMS, null ),
				new MN( 1, null, null, null, null ) );
		final String path = dir.resolve( "ok.zarr" ).toString();
		final MeshMetadata mesh;

		try (N5Writer n5 = IoUtils.createZarrWriter( path ))
		{
			final GeffPropertyWriter< MN > writer = new GeffPropertyWriter<>( nodes, ElementType.NODE )
					.id( ( java.util.function.ToLongFunction< MN > ) n -> n.id(), "<u8" );
			mesh = writer.addMesh( vertsFn, trisFn, vnormsFn, null );
			writer.write( n5, null, 0 );

			// The mesh metadata names the registered properties; triangle
			// normals were not registered.
			assertEquals( GeffPropertyWriter.MESH_VERTICES_PROP, mesh.getVertices() );
			assertEquals( GeffPropertyWriter.MESH_TRIANGLES_PROP, mesh.getTriangles() );
			assertEquals( GeffPropertyWriter.MESH_VERTEX_NORMALS_PROP, mesh.getVertexNormals() );
			assertNull( mesh.getTriangleNormals() );
		}

		// On disk: triangle data is int64 (spec), 1D flat; vertex data is
		// float32; values have one shape row per element.
		try (N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			final RandomAccessibleInterval< LongType > trisData = org.janelia.saalfeldlab.n5.imglib2.N5Utils.open( n5,
					"nodes/props/" + GeffPropertyWriter.MESH_TRIANGLES_PROP + "/data" );
			assertEquals( 1, trisData.numDimensions() );
			assertEquals( 12, trisData.dimension( 0 ) );
			final LongType t = trisData.randomAccess().setPositionAndGet( 1 );
			assertEquals( 1, t.get() );

			final RandomAccessibleInterval< FloatType > vertsData = org.janelia.saalfeldlab.n5.imglib2.N5Utils.open( n5,
					"nodes/props/" + GeffPropertyWriter.MESH_VERTICES_PROP + "/data" );
			assertEquals( 1, vertsData.numDimensions() );
			assertEquals( 12, vertsData.dimension( 0 ) );

		}

		// Round trip: metadata + data validate. The writer does not write
		// geff metadata, so the client writes it first — and only then opens
		// a reader, which caches the container attributes at open time.
		final GeffMetadata metadata = new GeffMetadata( "1.3", false );
		metadata.setNodePropsMetadata( Map.of(
				GeffPropertyWriter.MESH_VERTICES_PROP, new PropMetadata( GeffPropertyWriter.MESH_VERTICES_PROP, "float32", true, null, null, null ),
				GeffPropertyWriter.MESH_TRIANGLES_PROP, new PropMetadata( GeffPropertyWriter.MESH_TRIANGLES_PROP, "int64", true, null, null, null ),
				GeffPropertyWriter.MESH_VERTEX_NORMALS_PROP, new PropMetadata( GeffPropertyWriter.MESH_VERTEX_NORMALS_PROP, "float32", true, null, null, null ) ) );
		metadata.setGeffAxes( List.of(
				GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER ),
				GeffAxis.createSpaceAxis( "y", GeffAxis.UNIT_MICROMETER ),
				GeffAxis.createSpaceAxis( "z", GeffAxis.UNIT_MICROMETER ) ) );
		metadata.setMesh( mesh );
		GeffMetadata.writeToZarr( metadata, path );

		try (N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			final GeffMetadata read = GeffMetadata.readFromZarr( path );
			assertEquals( mesh, read.getMesh() );
			final GeffProperties props = PropertyReader.loadProperties( n5, ElementType.NODE );
			assertDoesNotThrow( () -> GeffValidator.validateMesh( read, props ) );
		}
	}

	/**
	 * The double flavor stores vertices with a float64 DType, and the 2-arg
	 * flavor registers no normals at all.
	 */
	@Test
	@DisplayName( "addMesh double flavor and 2-arg flavor" )
	void testAddMeshDoubleFlavor( @TempDir final Path dir ) throws IOException, org.litt.geff.GeffException
	{
		record DN( int id, double[] verts, long[] tris )
		{}
		final List< DN > nodes = List.of( new DN( 0, new double[] { 0, 0, 0, 1, 0, 0, 0, 1, 0 }, new long[] { 0, 1, 2 } ) );
		final ToDoubleArrayFunction< DN > dVertsFn = DN::verts;

		final String path = dir.resolve( "double.zarr" ).toString();
		try (N5Writer n5 = IoUtils.createZarrWriter( path ))
		{
			final GeffPropertyWriter< DN > writer = new GeffPropertyWriter<>( nodes, ElementType.NODE )
					.id( ( java.util.function.ToLongFunction< DN > ) n -> n.id(), "<u8" );
			final MeshMetadata mesh = writer.addMesh( dVertsFn, DN::tris );
			writer.write( n5, null, 0 );
			assertNull( mesh.getVertexNormals() );
		}

		try (N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			// Vertices are float64 in the double flavor.
			final RandomAccessibleInterval< ? > vertsData = org.janelia.saalfeldlab.n5.imglib2.N5Utils.open( n5,
					"nodes/props/" + GeffPropertyWriter.MESH_VERTICES_PROP + "/data" );
			assertTrue( vertsData.randomAccess().get() instanceof net.imglib2.type.numeric.real.DoubleType );
		}
	}

	/**
	 * A mesh violating the spec (triangle index out of bounds) fails the
	 * write, and nothing is written to the file.
	 */
	@Test
	@DisplayName( "addMesh validation rejects a bad mesh before writing" )
	void testAddMeshValidationFails( @TempDir final Path dir ) throws IOException, org.litt.geff.GeffException
	{
		// 3 vertices, but a triangle referencing vertex 5.
		final List< MN > nodes = List.of( new MN( 0, new float[] { 0, 0, 0, 1, 0, 0, 0, 1, 0 }, new long[] { 0, 1, 5 }, null, null ) );
		final String path = dir.resolve( "bad.zarr" ).toString();

		try (N5Writer n5 = IoUtils.createZarrWriter( path ))
		{
			final GeffPropertyWriter< MN > writer = new GeffPropertyWriter<>( nodes, ElementType.NODE )
					.id( ( java.util.function.ToLongFunction< MN > ) n -> n.id(), "<u8" );
			writer.addMesh( vertsFn, trisFn );
			assertTrue( assertThrows( GeffValidationException.class, () -> writer.write( n5, null, 0 ) )
					.getMessage().contains( "[0, 3)" ) );
		}

		// The failure happens before any dataset is written.
		try (N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			assertFalse( n5.exists( "nodes/props/" + GeffPropertyWriter.MESH_VERTICES_PROP ) );
		}
	}

	/**
	 * Normals registered but not aligned with their reference array are
	 * rejected: with both normals registered, the vertex normals being
	 * missing where vertices are present fails first (the validator checks
	 * vertex normals before triangle normals).
	 */
	@Test
	@DisplayName( "addMesh rejects misaligned normals" )
	void testAddMeshMisalignedNormals( @TempDir final Path dir ) throws IOException, org.litt.geff.GeffException
	{
		// Node 0 has a mesh, but its vertex normals accessor is missing.
		final List< MN > nodes = List.of( new MN( 0, TETRA_VERTS, TETRA_TRIS, null, null ) );
		final String path = dir.resolve( "misaligned.zarr" ).toString();

		try (N5Writer n5 = IoUtils.createZarrWriter( path ))
		{
			final GeffPropertyWriter< MN > writer = new GeffPropertyWriter<>( nodes, ElementType.NODE )
					.id( ( java.util.function.ToLongFunction< MN > ) n -> n.id(), "<u8" );
			writer.addMesh( vertsFn, trisFn, vnormsFn, tnormsFn );
			assertTrue( assertThrows( GeffValidationException.class, () -> writer.write( n5, null, 0 ) )
					.getMessage().contains( "vertex_normals" ) );
		}
	}
}
