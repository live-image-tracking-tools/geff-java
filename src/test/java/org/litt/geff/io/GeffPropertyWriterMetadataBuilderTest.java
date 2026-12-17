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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.ToLongFunction;

import org.janelia.saalfeldlab.n5.N5Reader;
import org.janelia.saalfeldlab.n5.N5Writer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.litt.geff.GeffAxis;
import org.litt.geff.GeffException;
import org.litt.geff.GeffMetadata;
import org.litt.geff.MeshMetadata;
import org.litt.geff.PropMetadata;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.FunctionTypes;
import org.litt.geff.props.FunctionTypes.ToDoubleArrayFunction;
import org.litt.geff.props.FunctionTypes.ToFloatArrayFunction;
import org.litt.geff.props.FunctionTypes.ToLongArrayFunction;
import org.litt.geff.props.FunctionTypes.ToStringFunction;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.Suppliers;
import org.litt.geff.validate.GeffValidator;

/**
 * Tests for {@link GeffPropertyWriter#newMetadataBuilder()}: the writer builds
 * the property manifest from its registered properties, folds in the mesh
 * specification, and the returned builder produces a valid, writable
 * {@link GeffMetadata}.
 */
public class GeffPropertyWriterMetadataBuilderTest
{

	record Node( int id, double x, double y, String name, double[] poly )
	{}

	@Test
	@DisplayName( "newMetadataBuilder pre-fills version, directed, manifest and mesh" )
	void testManifest( @TempDir final Path dir ) throws IOException
	{
		final String path = dir.resolve( "manifest.geff" ).toString();

		// One missing polygon entry (the empty array) to exercise the
		// var-length flag.
		final List< Node > nodes = List.of(
				new Node( 0, 1., 2., "Cell A", new double[] { 0, 0, 1, 0, 1, 1 } ),
				new Node( 1, 4., 5., "Cell BB", new double[] { 0, 0, 2, 0, 2, 1, 1, 2 } ),
				new Node( 2, 7., 8., "Cell CCC", new double[ 0 ] ) );

		final ToStringFunction< Node > nameFn2 = Node::name;
		final ToFloatArrayFunction< Node > meshVerticesFn = n -> new float[] { 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1 };
		final ToLongArrayFunction< Node > meshTrianglesFn = n -> new long[] { 0, 1, 2 };
		final ToDoubleArrayFunction< Node > polyFn = Node::poly;
		final ToLongArrayFunction< Node > polyDims = n -> new long[] { n.poly().length / 2, 2 };
		final ToLongFunction< Node > idFn = n -> ( long ) n.id();

		final GeffPropertyWriter< Node > writer = new GeffPropertyWriter<>( nodes, ElementType.NODE )
				.id( idFn, "<u8" )
				.add( "x", Node::x )
				.add( "y", Node::y )
				.add( "name", nameFn2 )
				.add( "polygon", polyFn, 2, polyDims );
		writer.addMesh( meshVerticesFn, meshTrianglesFn );
		try (final N5Writer n5 = IoUtils.createZarrWriter( path ))
		{
			writer.write( n5, null, 0 );
		}

		final GeffMetadata metadata = writer.newMetadataBuilder().build();

		// Defaults.
		assertEquals( GeffMetadata.SPEC_VERSION, metadata.getGeffVersion() );
		assertTrue( metadata.isDirected() );

		// Manifest: identifiers, effective dtypes, var-length flags. The
		// string property is reported as a string ("str"), matching what the
		// writer stores, and the mesh properties are in the manifest.
		final Map< String, PropMetadata > manifest = metadata.getNodePropsMetadata();
		assertEquals(
				List.of( "x", "y", "name", "polygon", "mesh_vertices", "mesh_triangles" ),
				List.copyOf( manifest.keySet() ), "manifest order follows registration order" );
		assertEquals( new PropMetadata( "x", "float64", false, null, null, null ), manifest.get( "x" ) );
		assertEquals( new PropMetadata( "y", "float64", false, null, null, null ), manifest.get( "y" ) );
		assertEquals( new PropMetadata( "name", "str", false, null, null, null ), manifest.get( "name" ) );
		assertEquals( new PropMetadata( "polygon", "float64", true, null, null, null ), manifest.get( "polygon" ) );
		assertEquals( new PropMetadata( "mesh_vertices", "float32", true, null, null, null ), manifest.get( "mesh_vertices" ) );
		assertEquals( new PropMetadata( "mesh_triangles", "int64", true, null, null, null ), manifest.get( "mesh_triangles" ) );

		// The mesh specification from addMesh is folded in.
		assertNotNull( metadata.getMesh() );
		assertEquals( MeshMetadata.class, metadata.getMesh().getClass() );
		assertEquals( "mesh_vertices", metadata.getMesh().getVertices() );
		assertEquals( "mesh_triangles", metadata.getMesh().getTriangles() );

		// Amend directedness.
		assertFalse( writer.newMetadataBuilder().directed( false ).build().isDirected() );
	}

	@Test
	@DisplayName( "build() enforces the mesh rules against the axes: 3 space axes required" )
	void testMeshAxesAtBuild( @TempDir final Path dir ) throws IOException, GeffException
	{
		final List< Node > nodes = List.of(
				new Node( 0, 1., 2., "A", new double[] { 0, 0, 1, 0, 1, 1 } ),
				new Node( 1, 4., 5., "B", new double[] { 0, 0, 2, 0, 2, 1, 1, 2 } ) );

		final ToFloatArrayFunction< Node > meshVerticesFn = n -> new float[] { 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1 };
		final ToLongArrayFunction< Node > meshTrianglesFn = n -> new long[] { 0, 1, 2 };
		final ToLongFunction< Node > idFn = n -> ( long ) n.id();

		final GeffPropertyWriter< Node > writer = new GeffPropertyWriter<>( nodes, ElementType.NODE )
				.id( idFn, "<u8" )
				.add( "x", Node::x );
		writer.addMesh( meshVerticesFn, meshTrianglesFn );
		try (final N5Writer n5 = IoUtils.createZarrWriter( dir.resolve( "axes.geff" ).toString() ))
		{
			writer.write( n5, null, 0 );
		}

		/*
		 * The "exactly 3 space axes" rule is a data-validation rule (checked by
		 * GeffValidator), not a metadata cross-check: build() accepts 2 space
		 * axes, and the validator rejects them.
		 */
		final GeffMetadata metadata2 = writer.newMetadataBuilder()
				.axes(
						GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER ),
						GeffAxis.createSpaceAxis( "y", GeffAxis.UNIT_MICROMETER ) )
				.build();
		GeffMetadata.writeToZarr( metadata2, dir.resolve( "axes.geff" ).toString() );
		try (final N5Reader n5 = IoUtils.openZarrReader( dir.resolve( "axes.geff" ).toString() ))
		{
			final GeffProperties props = PropertyReader.loadProperties( n5, ElementType.NODE );
			// The mesh-only validator reports rather than throws.
			assertFalse( GeffValidator.validateMesh( metadata2, props ).isValid() );
		}

		// 3 space axes: build() succeeds, and the mesh validates. The geff
		// metadata is written before opening the reader, which caches the
		// container attributes at open time; loadProperties is
		// metadata-driven, so the mesh properties must be in the manifest.
		final GeffMetadata metadata = writer.newMetadataBuilder()
				.axes(
						GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER ),
						GeffAxis.createSpaceAxis( "y", GeffAxis.UNIT_MICROMETER ),
						GeffAxis.createSpaceAxis( "z", GeffAxis.UNIT_MICROMETER ) )
				.build();
		GeffMetadata.writeToZarr( metadata, dir.resolve( "axes.geff" ).toString() );
		try (final N5Reader n5 = IoUtils.openZarrReader( dir.resolve( "axes.geff" ).toString() ))
		{
			final GeffProperties props = PropertyReader.loadProperties( n5, ElementType.NODE );
			assertDoesNotThrow( () -> GeffValidator.validateMesh( metadata, props ) );
		}
	}

	@Test
	@DisplayName( "newMetadataBuilder without an id property throws" )
	void testNoId()
	{
		final GeffPropertyWriter< Node > writer = new GeffPropertyWriter<>( List.of(), ElementType.NODE );
		assertThrows( IllegalStateException.class, writer::newMetadataBuilder );
	}

	@Test
	@DisplayName( "fillFrom composes node and edge writers onto one builder, leaving graph-level settings untouched" )
	void testFillFromComposesWriters()
	{
		final GeffPropertyWriter< Node > nodeWriter = new GeffPropertyWriter<>( List.of(
				new Node( 0, 1., 2., "A", new double[ 0 ] ),
				new Node( 1, 4., 5., "B", new double[ 0 ] ) ), ElementType.NODE )
						.id( ( ToLongFunction< Node > ) n -> ( long ) n.id(), "<u8" )
						.add( "x", Node::x )
						.add( "y", Node::y );

		record Edge( int source, int target, double weight )
		{}
		final GeffPropertyWriter< Edge > edgeWriter = new GeffPropertyWriter<>( List.of(
				new Edge( 0, 1, 1.5 ) ), ElementType.EDGE )
						.id( ( FunctionTypes.ToLongArrayFunction< Edge > ) e -> new long[] { e.source(), e.target() }, 2, "<u8" )
						.add( "weight", Edge::weight );

		final GeffMetadata metadata = GeffMetadata.builder()
				.directed( false )
				.axes( new GeffAxis( "x", GeffAxis.TYPE_SPACE, GeffAxis.UNIT_MICROMETER ) )
				.fillFrom( nodeWriter )
				.fillFrom( edgeWriter )
				.build();

		// Graph-level settings set before fillFrom are preserved.
		assertFalse( metadata.isDirected() );
		assertEquals( GeffMetadata.SPEC_VERSION, metadata.getGeffVersion() );
		assertEquals( 1, metadata.getGeffAxes().size() );

		// Both manifests are filled, each in its own map.
		assertEquals( List.of( "x", "y" ), List.copyOf( metadata.getNodePropsMetadata().keySet() ) );
		assertEquals( List.of( "weight" ), List.copyOf( metadata.getEdgePropsMetadata().keySet() ) );
	}

	@Test
	@DisplayName( "addMesh on an edge writer throws" )
	void testMeshOnEdgeWriterThrows()
	{
		record Edge( int source, int target )
		{}
		final GeffPropertyWriter< Edge > writer = new GeffPropertyWriter<>( List.<Edge>of(), ElementType.EDGE )
				.id( ( FunctionTypes.ToLongArrayFunction< Edge > ) e -> new long[] { e.source(), e.target() }, 2, "<u8" );
		assertThrows( IllegalArgumentException.class,
				() -> writer.addMesh( ( ToFloatArrayFunction< Edge > ) e -> null, ( ToLongArrayFunction< Edge > ) e -> null ) );
	}

	@Test
	@DisplayName( "two-accessor edge id: the [source, target] pair" )
	void testTwoAccessorEdgeId( @TempDir final Path dir ) throws IOException, GeffException
	{
		record Edge( long source, long target, double weight )
		{}
		final List< Edge > edges = List.of(
				new Edge( 0, 1, 1.5 ),
				new Edge( 1, 2, 2.5 ) );
		final String path = dir.resolve( "twoid.geff" ).toString();
		try (final N5Writer n5 = IoUtils.createZarrWriter( path ))
		{
			new GeffPropertyWriter<>( edges, ElementType.EDGE )
					.id( Edge::source, Edge::target, "<u8" )
					.add( "weight", Edge::weight )
					.write( n5, null, 0 );
		}

		try (final N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			final GeffProperties props = PropertyReader.loadProperties( n5, ElementType.EDGE );
			// The id is a fixed-length vector of 2 values per edge.
			assertEquals( 1, props.id().numDimensions() );
			assertEquals( 2, props.id().values().dimension( 0 ) );
			final java.util.function.Supplier< long[] > id = Suppliers.asLongArraySupplier( props.id() );
			props.elementIndex().set( 0 );
			assertArrayEquals( new long[] { 0, 1 }, id.get() );
			props.elementIndex().set( 1 );
			assertArrayEquals( new long[] { 1, 2 }, id.get() );
		}
	}

	@Test
	@DisplayName( "edge writers fill the edge manifest, not the node one" )
	void testEdgeManifest( @TempDir final Path dir ) throws IOException
	{
		record Edge( int source, int target, double weight )
		{}
		final List< Edge > edges = List.of(
				new Edge( 0, 1, 1.5 ),
				new Edge( 1, 2, 2.5 ) );
		final org.litt.geff.props.FunctionTypes.ToLongArrayFunction< Edge > edgeIdFn = e -> new long[] { e.source(), e.target() };
		final GeffPropertyWriter< Edge > writer = new GeffPropertyWriter<>( edges, ElementType.EDGE )
				.id( edgeIdFn, 2, "<u8" )
				.add( "weight", Edge::weight );
		try (final N5Writer n5 = IoUtils.createZarrWriter( dir.resolve( "edges.geff" ).toString() ))
		{
			writer.write( n5, null, 0 );
		}

		final GeffMetadata metadata = writer.newMetadataBuilder().build();
		assertEquals( new PropMetadata( "weight", "float64", false, null, null, null ),
				metadata.getEdgePropsMetadata().get( "weight" ) );
		assertTrue( metadata.getNodePropsMetadata().isEmpty() );
	}

	@Test
	@DisplayName( "round trip: the built metadata written to disk reads back equal" )
	void testRoundTrip( @TempDir final Path dir ) throws IOException
	{
		final String path = dir.resolve( "roundtrip.geff" ).toString();
		final List< Node > nodes = List.of(
				new Node( 0, 1., 2., "A", new double[] { 0, 0, 1, 0, 1, 1 } ),
				new Node( 1, 4., 5., "B", new double[] { 0, 0, 2, 0, 2, 1, 1, 2 } ) );

		final ToLongFunction< Node > idFn = n -> ( long ) n.id();
		final GeffPropertyWriter< Node > writer = new GeffPropertyWriter<>( nodes, ElementType.NODE )
				.id( idFn, "<u8" )
				.add( "x", Node::x );
		try (final N5Writer n5 = IoUtils.createZarrWriter( path ))
		{
			writer.write( n5, null, 0 );
		}
		GeffMetadata.writeToZarr( writer.newMetadataBuilder()
				.axes( new GeffAxis( "t", GeffAxis.TYPE_TIME, "second" ) )
				.build(), path );

		assertEquals( GeffMetadata.readFromZarr( path ), writer.newMetadataBuilder()
				.axes( new GeffAxis( "t", GeffAxis.TYPE_TIME, "second" ) )
				.build() );
	}
}
