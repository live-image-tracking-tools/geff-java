/*-
 * #%L
 * geff-java
 * %%
 * Copyright (C) 2025 - 2026 Ko Sugawara, Jean-Yves Tinevez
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
package org.litt.geff;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Round-trip tests for {@link GeffMetadata}: write metadata to a Zarr
 * container, read it back, and check that every component survives.
 */
public class GeffMetadataRoundTripTest
{

	/**
	 * Read the user attributes of a group (the {@code attributes} member of
	 * its Zarr v3 {@code zarr.json}) and parse it into a map, so that
	 * assertions can be made on the raw JSON content.
	 */
	@SuppressWarnings( "unchecked" )
	private static Map< String, Object > readZattrs( final String groupPath ) throws IOException
	{
		final JsonObject root = JsonParser.parseString( Files.readString( Path.of( groupPath, "zarr.json" ) ) ).getAsJsonObject();
		return new Gson().fromJson( root.get( "attributes" ), Map.class );
	}

	/**
	 * Read the raw JSON text of the {@code attributes} member of the group's
	 * {@code zarr.json}, for hand-edited round-trip tests.
	 */
	private static String readZattrsJson( final String groupPath ) throws IOException
	{
		final JsonObject root = JsonParser.parseString( Files.readString( Path.of( groupPath, "zarr.json" ) ) ).getAsJsonObject();
		return root.get( "attributes" ).toString();
	}

	/**
	 * Replace the {@code attributes} member of the group's {@code zarr.json}
	 * with the given JSON text.
	 */
	private static void writeZattrsJson( final String groupPath, final String attributesJson ) throws IOException
	{
		final Path zarrJson = Path.of( groupPath, "zarr.json" );
		final JsonObject root = JsonParser.parseString( Files.readString( zarrJson ) ).getAsJsonObject();
		root.add( "attributes", JsonParser.parseString( attributesJson ) );
		Files.writeString( zarrJson, root.toString() );
	}

	@Test
	@DisplayName( "Round trip all metadata components through Zarr" )
	void testFullRoundTrip( @TempDir final Path tempDir ) throws IOException
	{
		final String path = tempDir.resolve( "full.zarr" ).toString();

		final GeffMetadata metadata = new GeffMetadata( "1.3", true );
		metadata.setGeffAxes( List.of(
				GeffAxis.createTimeAxis( "t", GeffAxis.UNIT_SECOND, 0.0, 10.0 ),
				GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER, 0.0, 100.0 ),
				GeffAxis.createSpaceAxis( "y", GeffAxis.UNIT_MICROMETER, 0.0, 100.0 ) ) );
		final GeffAxis tAxis = metadata.getGeffAxes().get( 0 );
		tAxis.setScale( 0.5 );
		tAxis.setScaledUnit( "s" );
		tAxis.setOffset( 2.0 );

		metadata.setNodePropsMetadata( Map.of(
				"x", new PropMetadata( "x", "float64", false, GeffAxis.UNIT_MICROMETER, null, null ),
				"seg_id", new PropMetadata( "seg_id", "uint16", false, null, null, null ),
				"mesh_vertices", new PropMetadata( "mesh_vertices", "float32", true, GeffAxis.UNIT_MICROMETER, null, null ),
				"mesh_triangles", new PropMetadata( "mesh_triangles", "int64", true, null, null, null ),
				"mesh_vertex_normals", new PropMetadata( "mesh_vertex_normals", "float32", true, null, null, null ) ) );
		metadata.setEdgePropsMetadata( new HashMap<>() );
		metadata.setTrackNodeProps( Map.of( "lineage", "track_id", "tracklet", "tracklet_id" ) );
		metadata.setSphere( "radius" );
		metadata.setEllipsoid( "covariance" );
		metadata.setPolygon( "outline" );
		metadata.setMesh( new MeshMetadata( "mesh_vertices", "mesh_triangles", "mesh_vertex_normals", null ) );
		metadata.getMesh().setVertexAxes( List.of( "x", "y" ) );
		metadata.setDisplayHints( new GeffDisplayHints( "x", "y", null, "t" ) );
		metadata.setRelatedObjects( new RelatedObjects()
				.image( "../raw/" )
				.labels( "../segmentation/", "seg_id" )
				.geff( "../subgraph" ) );
		metadata.setExtra( Map.of( "source", "TrackMate" ) );

		GeffMetadata.writeToZarr( metadata, path );
		final GeffMetadata read = GeffMetadata.readFromZarr( path );

		assertEquals( metadata, read );
		assertEquals( 0.5, read.getGeffAxes().get( 0 ).getScale(), 1e-12 );
		assertEquals( "s", read.getGeffAxes().get( 0 ).getScaledUnit() );
		assertEquals( 2.0, read.getGeffAxes().get( 0 ).getOffset(), 1e-12 );
		assertEquals( "covariance", read.getEllipsoid() );
		assertEquals( "outline", read.getPolygon() );
		assertEquals( List.of( "x", "y" ), read.getMesh().getVertexAxes() );

		final RelatedObjects related = read.getRelatedObjects();
		assertNotNull( related );
		assertEquals( 3, related.size() );
		assertEquals( "seg_id", related.getLabels().get( 0 ).getNodeProp() );
		assertEquals( List.of( "../raw/" ), related.getImagePaths() );
		assertEquals( 1, related.getGeffObjects().size() );

		// Raw JSON content checks
		final Map< String, Object > zattrs = readZattrs( path );
		@SuppressWarnings( "unchecked" )
		final Map< String, Object > geff = ( Map< String, Object > ) zattrs.get( "geff" );
		assertEquals( List.of( "geff_version", "directed", "axes", "node_props_metadata", "edge_props_metadata",
				"track_node_props", "sphere", "ellipsoid", "polygon", "mesh", "display_hints", "related_objects", "extra" ),
				List.copyOf( geff.keySet() ), "keys should be written in specification order" );
		assertTrue( geff.containsKey( "ellipsoid" ) && geff.containsKey( "polygon" ) );
		@SuppressWarnings( "unchecked" )
		final Map< String, Object > labelObject = ( Map< String, Object > ) ( ( List< ? > ) geff.get( "related_objects" ) ).get( 1 );
		assertEquals( "seg_id", labelObject.get( "node_prop" ), "node_prop must be written, not the deprecated label_prop" );
	}

	@Test
	@DisplayName( "Read legacy label_prop and write node_prop" )
	void testLegacyLabelProp( @TempDir final Path tempDir ) throws IOException
	{
		final String path = tempDir.resolve( "legacy.zarr" ).toString();
		GeffMetadata.writeToZarr( new GeffMetadata( "1.3", false ), path );

		// Hand-write a related_objects entry using the deprecated key.
		writeZattrsJson( path, readZattrsJson( path ).replace( "}}",
				"},\"related_objects\":[{\"type\":\"labels\",\"path\":\"../seg/\",\"label_prop\":\"cell_id\"}]}" ) );

		final GeffMetadata read = GeffMetadata.readFromZarr( path );
		assertNotNull( read.getRelatedObjects() );
		assertEquals( "cell_id", read.getRelatedObjects().getLabels().get( 0 ).getNodeProp(),
				"the deprecated label_prop key must be read as node_prop" );

		// Re-writing must emit node_prop.
		final String out = tempDir.resolve( "rewritten.zarr" ).toString();
		GeffMetadata.writeToZarr( read, out );
		@SuppressWarnings( "unchecked" )
		final Map< String, Object > geff = ( Map< String, Object > ) readZattrs( out ).get( "geff" );
		@SuppressWarnings( "unchecked" )
		final Map< String, Object > labelObject = ( Map< String, Object > ) ( ( List< ? > ) geff.get( "related_objects" ) ).get( 0 );
		assertEquals( "cell_id", labelObject.get( "node_prop" ) );
		assertTrue( !labelObject.containsKey( "label_prop" ), "the deprecated label_prop key must not be written" );
	}

	@SuppressWarnings( "unchecked" )
	@Test
	@DisplayName( "Unknown geff attributes round-trip losslessly" )
	void testUnknownAttributes( @TempDir final Path tempDir ) throws IOException
	{
		final String path = tempDir.resolve( "unknown.zarr" ).toString();
		GeffMetadata.writeToZarr( new GeffMetadata( "1.3", true ), path );

		// Hand-write an attribute that this version of the library does not
		// know about, as a future version of the spec would.
		final String json = readZattrsJson( path );
		final String withUnknown = json.replace( "}}",
				"},\"future_thing\":{\"a\":[1,2,3],\"b\":\"yes\"},\"another\":42}" );
		assertTrue( !withUnknown.equals( json ), "the hand-edited attributes must differ from the written ones" );
		writeZattrsJson( path, withUnknown );

		final GeffMetadata read = GeffMetadata.readFromZarr( path );
		assertEquals( 2, read.getUnknownAttributes().size() );
		final Map< String, Object > future = ( Map< String, Object > ) read.getUnknownAttributes().get( "future_thing" );
		assertEquals( List.of( 1.0, 2.0, 3.0 ), future.get( "a" ) );
		assertEquals( 42.0, read.getUnknownAttributes().get( "another" ) );

		// And they must be written back unchanged.
		final String out = tempDir.resolve( "rewritten.zarr" ).toString();
		GeffMetadata.writeToZarr( read, out );
		final Map< String, Object > geff = ( Map< String, Object > ) readZattrs( out ).get( "geff" );
		assertEquals( List.of( 1.0, 2.0, 3.0 ), ( ( Map< String, Object > ) geff.get( "future_thing" ) ).get( "a" ) );
		assertEquals( 42.0, geff.get( "another" ) );
	}

	@Test
	@DisplayName( "Null optional attributes are reported as absent" )
	void testNullOptionalAttributes( @TempDir final Path tempDir ) throws IOException
	{
		final String path = tempDir.resolve( "nulls.zarr" ).toString();
		GeffMetadata.writeToZarr( new GeffMetadata( "1.3", true ), path );

		// Hand-write explicit nulls, as the Python implementation does for
		// optional fields it leaves unset.
		writeZattrsJson( path, readZattrsJson( path ).replace( "}}", "},\"axes\":null,\"sphere\":null}" ) );

		final GeffMetadata read = GeffMetadata.readFromZarr( path );
		assertNull( read.getGeffAxes() );
		assertNull( read.getSphere() );
	}

	@Test
	@DisplayName( "Unknown keys in props metadata round-trip losslessly" )
	void testUnknownPropMetadataAttributes( @TempDir final Path tempDir ) throws IOException
	{
		final String path = tempDir.resolve( "props.zarr" ).toString();
		final GeffMetadata metadata = new GeffMetadata( "1.3", true );
		metadata.setNodePropsMetadata( Map.of( "x", new PropMetadata( "x", "float64", null, GeffAxis.UNIT_MICROMETER, null, null ) ) );
		GeffMetadata.writeToZarr( metadata, path );

		// Hand-write an extra key inside a property metadata dict, as a
		// future version of the spec would, and omit the optional varlength.
		final String json = readZattrsJson( path );
		final String withUnknown = json.replace( "{\"identifier\":\"x\",\"dtype\":\"float64\",\"unit\":\"micrometer\"}",
				"{\"identifier\":\"x\",\"dtype\":\"float64\",\"unit\":\"micrometer\",\"future_thing\":{\"a\":1},\"smoothing\":true}" );
		assertTrue( !withUnknown.equals( json ), "the hand-edited attributes must differ from the written ones" );
		writeZattrsJson( path, withUnknown );

		final GeffMetadata read = GeffMetadata.readFromZarr( path );
		final PropMetadata xProp = read.getNodePropsMetadata().get( "x" );
		assertEquals( "x", xProp.getIdentifier() );
		assertEquals( "float64", xProp.getDtype() );
		assertNull( xProp.getVarlength(), "an omitted varlength must be read as absent" );
		assertEquals( 2, xProp.getUnknownAttributes().size() );
		assertEquals( 1.0, ( ( Map< ?, ? > ) xProp.getUnknownAttributes().get( "future_thing" ) ).get( "a" ) );
		assertEquals( Boolean.TRUE, xProp.getUnknownAttributes().get( "smoothing" ) );

		// And they must be written back unchanged, with known keys first.
		@SuppressWarnings( "unchecked" )
		final Map< String, Object > geff = ( Map< String, Object > ) readZattrs( path ).get( "geff" );
		@SuppressWarnings( "unchecked" )
		final Map< String, Object > xMeta = ( Map< String, Object > ) ( ( Map< ?, ? > ) geff.get( "node_props_metadata" ) ).get( "x" );
		assertEquals( List.of( "identifier", "dtype", "unit", "future_thing", "smoothing" ), List.copyOf( xMeta.keySet() ),
				"known keys first in specification order, then unknown keys" );
		assertEquals( 1.0, ( ( Map< ?, ? > ) xMeta.get( "future_thing" ) ).get( "a" ) );
	}

	@Test
	@DisplayName( "Props metadata identifier falls back to the map key" )
	void testPropMetadataIdentifierFallback( @TempDir final Path tempDir ) throws IOException
	{
		final String path = tempDir.resolve( "noid.zarr" ).toString();
		GeffMetadata.writeToZarr( new GeffMetadata( "1.3", true ), path );

		// Hand-write a props metadata entry that does not carry its
		// identifier, as the identifier is redundant with the map key.
		writeZattrsJson( path, readZattrsJson( path ).replace( "}}", "},\"node_props_metadata\":{\"trackmate_spot_id\":{\"dtype\":\"uint64\"}}}" ) );

		final GeffMetadata read = GeffMetadata.readFromZarr( path );
		final PropMetadata prop = read.getNodePropsMetadata().get( "trackmate_spot_id" );
		assertNotNull( prop );
		assertEquals( "trackmate_spot_id", prop.getIdentifier(), "the identifier must fall back to the map key" );
		assertEquals( "uint64", prop.getDtype() );

		// Re-writing restores the identifier into the dict, as the spec
		// requires it.
		GeffMetadata.writeToZarr( read, path );
		@SuppressWarnings( "unchecked" )
		final Map< String, Object > geff = ( Map< String, Object > ) readZattrs( path ).get( "geff" );
		@SuppressWarnings( "unchecked" )
		final Map< String, Object > propMeta = ( Map< String, Object > ) ( ( Map< ?, ? > ) geff.get( "node_props_metadata" ) ).get( "trackmate_spot_id" );
		assertEquals( "trackmate_spot_id", propMeta.get( "identifier" ) );
	}

	@Test
	@DisplayName( "Display hints referencing undeclared axes are rejected on read" )
	void testInvalidDisplayHintsOnRead( @TempDir final Path tempDir ) throws IOException
	{
		final String path = tempDir.resolve( "badhints.zarr" ).toString();
		final GeffMetadata metadata = new GeffMetadata( "1.3", true );
		metadata.setGeffAxes( List.of(
				GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER ),
				GeffAxis.createSpaceAxis( "y", GeffAxis.UNIT_MICROMETER ) ) );
		GeffMetadata.writeToZarr( metadata, path );

		writeZattrsJson( path, readZattrsJson( path ).replace( "}}", "},\"display_hints\":{\"display_horizontal\":\"nope\",\"display_vertical\":\"nada\"}}" ) );

		assertThrows( IllegalArgumentException.class, () -> GeffMetadata.readFromZarr( path ),
				"display hints naming undeclared axes must be rejected" );
	}

	@Test
	@DisplayName( "MeshMetadata objects differing only in vertex_axes are not equal" )
	void testMeshMetadataVertexAxesEquality()
	{
		final MeshMetadata a = new MeshMetadata( "mesh_vertices", "mesh_triangles", "mesh_vertex_normals", null );
		final MeshMetadata b = new MeshMetadata( "mesh_vertices", "mesh_triangles", "mesh_vertex_normals", null );
		b.setVertexAxes( List.of( "x", "y" ) );
		assertNotEquals( a, b, "vertex_axes must take part in equality" );
		assertEquals( a, new MeshMetadata( "mesh_vertices", "mesh_triangles", "mesh_vertex_normals", null ) );
		assertNotEquals( a.hashCode(), b.hashCode() );
	}

	@Test
	@DisplayName( "Mesh metadata without vertices or triangles is rejected" )
	void testMeshMetadataRequiredFields()
	{
		assertThrows( IllegalArgumentException.class, () -> new MeshMetadata( null, "mesh_triangles" ).validate(), "vertices is required" );
		assertThrows( IllegalArgumentException.class, () -> new MeshMetadata( "mesh_vertices", null ).validate(), "triangles is required" );
		assertThrows( IllegalArgumentException.class, () -> new MeshMetadata( "", "mesh_triangles" ).validate(), "vertices cannot be empty" );
	}

	@Test
	@DisplayName( "Mesh metadata naming an undeclared property is rejected" )
	void testMeshMetadataUnknownProperty( @TempDir final Path tempDir ) throws IOException
	{
		final String path = tempDir.resolve( "unknownprop.zarr" ).toString();
		final GeffMetadata metadata = new GeffMetadata( "1.3", false );
		metadata.setNodePropsMetadata( Map.of( "mesh_vertices", new PropMetadata( "mesh_vertices", "float32", true, null, null, null ) ) );
		// Setters only self-validate; cross-references are checked by validate(),
		// on read and on write.
		metadata.setMesh( new MeshMetadata( "mesh_vertices", "nope" ) );
		assertThrows( IllegalArgumentException.class, metadata::validate, "triangles must name a declared property" );

		// Late binding: if the mesh is set before the props, validation on
		// write still catches it.
		final GeffMetadata late = new GeffMetadata( "1.3", false );
		late.setMesh( new MeshMetadata( "mesh_vertices", "mesh_triangles" ) );
		late.setNodePropsMetadata( Map.of( "mesh_vertices", new PropMetadata( "mesh_vertices", "float32", true, null, null, null ) ) );
		assertThrows( IllegalArgumentException.class, () -> GeffMetadata.writeToZarr( late, path ), "write must validate the mesh cross-references" );
	}

	@Test
	@DisplayName( "Mesh vertex_axes must name declared axes of spatial type" )
	void testMeshMetadataVertexAxes( @TempDir final Path tempDir ) throws IOException
	{
		final String path = tempDir.resolve( "vertexaxes.zarr" ).toString();
		final GeffMetadata metadata = new GeffMetadata( "1.3", false );
		metadata.setGeffAxes( List.of(
				GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER ),
				GeffAxis.createTimeAxis( "t", GeffAxis.UNIT_SECOND ) ) );
		metadata.setNodePropsMetadata( Map.of(
				"mesh_vertices", new PropMetadata( "mesh_vertices", "float32", true, null, null, null ),
				"mesh_triangles", new PropMetadata( "mesh_triangles", "int64", true, null, null, null ) ) );

		final MeshMetadata bad1 = new MeshMetadata( "mesh_vertices", "mesh_triangles" );
		bad1.setVertexAxes( List.of( "x", "nope" ) );
		metadata.setMesh( bad1 );
		assertThrows( IllegalArgumentException.class, metadata::validate, "vertex_axes must name declared axes" );

		final MeshMetadata bad2 = new MeshMetadata( "mesh_vertices", "mesh_triangles" );
		bad2.setVertexAxes( List.of( "x", "t" ) );
		metadata.setMesh( bad2 );
		assertThrows( IllegalArgumentException.class, metadata::validate, "vertex_axes must name spatial axes" );

		// Late binding: with no axes declared, the vertex_axes check is
		// skipped, but declaring axes afterwards makes the write fail.
		final MeshMetadata ok = new MeshMetadata( "mesh_vertices", "mesh_triangles" );
		ok.setVertexAxes( List.of( "x", "y" ) );
		final GeffMetadata noAxes = new GeffMetadata( "1.3", false );
		noAxes.setNodePropsMetadata( metadata.getNodePropsMetadata() );
		noAxes.setMesh( ok );
		noAxes.validate(); // no axes declared: skipped silently
		noAxes.setGeffAxes( List.of( GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER ) ) );
		assertThrows( IllegalArgumentException.class, () -> GeffMetadata.writeToZarr( noAxes, path ), "write must reject vertex_axes naming an undeclared axis" );
	}

	@Test
	@DisplayName( "Mesh vertex_axes resolution: explicit list, default spatial order, permutation" )
	void testMeshVertexAxesResolution()
	{
		// No mesh: empty resolution.
		final GeffMetadata noMesh = new GeffMetadata( "1.3", false );
		assertEquals( List.of(), noMesh.getMeshVertexAxes() );
		assertNull( noMesh.getMeshVertexColumnPermutation() );

		final List< GeffAxis > axes = List.of(
				GeffAxis.createTimeAxis( "t", GeffAxis.UNIT_SECOND ),
				GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER ),
				GeffAxis.createSpaceAxis( "y", GeffAxis.UNIT_MICROMETER ),
				GeffAxis.createSpaceAxis( "z", GeffAxis.UNIT_MICROMETER ) );
		final Map< String, PropMetadata > props = Map.of(
				"mesh_vertices", new PropMetadata( "mesh_vertices", "float32", true, null, null, null ),
				"mesh_triangles", new PropMetadata( "mesh_triangles", "int64", true, null, null, null ) );

		// Default: the spatial axes in declaration order; permutation is identity.
		final GeffMetadata implicit = new GeffMetadata( "1.3", false );
		implicit.setGeffAxes( axes );
		implicit.setNodePropsMetadata( props );
		implicit.setMesh( new MeshMetadata( "mesh_vertices", "mesh_triangles" ) );
		assertEquals( List.of( "x", "y", "z" ), implicit.getMeshVertexAxes() );
		assertArrayEquals( new int[] { 0, 1, 2 }, implicit.getMeshVertexColumnPermutation() );

		// Explicit vertex_axes reordering the columns.
		final MeshMetadata mesh = new MeshMetadata( "mesh_vertices", "mesh_triangles" );
		mesh.setVertexAxes( List.of( "y", "x", "z" ) );
		implicit.setMesh( mesh );
		assertEquals( List.of( "y", "x", "z" ), implicit.getMeshVertexAxes() );
		assertArrayEquals( new int[] { 1, 0, 2 }, implicit.getMeshVertexColumnPermutation() );

		// No axes declared: the explicit list is the only order information.
		final GeffMetadata noAxes = new GeffMetadata( "1.3", false );
		noAxes.setNodePropsMetadata( props );
		noAxes.setMesh( mesh );
		assertEquals( List.of( "y", "x", "z" ), noAxes.getMeshVertexAxes() );
		assertNull( noAxes.getMeshVertexColumnPermutation() );
	}

	@Test
	@DisplayName( "Mesh vertex_axes must have one entry per spatial axis" )
	void testMeshVertexAxesLength()
	{
		final GeffMetadata metadata = new GeffMetadata( "1.3", false );
		metadata.setGeffAxes( List.of(
				GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER ),
				GeffAxis.createSpaceAxis( "y", GeffAxis.UNIT_MICROMETER ),
				GeffAxis.createSpaceAxis( "z", GeffAxis.UNIT_MICROMETER ) ) );
		metadata.setNodePropsMetadata( Map.of(
				"mesh_vertices", new PropMetadata( "mesh_vertices", "float32", true, null, null, null ),
				"mesh_triangles", new PropMetadata( "mesh_triangles", "int64", true, null, null, null ) ) );

		final MeshMetadata mesh = new MeshMetadata( "mesh_vertices", "mesh_triangles" );
		mesh.setVertexAxes( List.of( "x", "y" ) );
		metadata.setMesh( mesh );
		assertThrows( IllegalArgumentException.class, metadata::validate,
				"vertex_axes must name one axis per spatial axis" );
	}
}
