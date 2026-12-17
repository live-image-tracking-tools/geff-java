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
package org.litt.geff;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link GeffMetadata.Builder}: fluent construction, and the
 * cross-field consistency checks enforced once at
 * {@link GeffMetadata.Builder#build()}.
 */
public class GeffMetadataBuilderTest
{

	@Test
	@DisplayName( "build() produces a valid metadata equal to a setter-built one" )
	void testBuildEqualsSetterBuilt()
	{
		final List< GeffAxis > axes = List.of(
				new GeffAxis( "t", GeffAxis.TYPE_TIME, GeffAxis.UNIT_SECOND ),
				new GeffAxis( "x", GeffAxis.TYPE_SPACE, GeffAxis.UNIT_MICROMETER ),
				new GeffAxis( "y", GeffAxis.TYPE_SPACE, GeffAxis.UNIT_MICROMETER ) );
		final Map< String, PropMetadata > props = new LinkedHashMap<>();
		props.put( "t", new PropMetadata( "t", "float64", false, "second", null, null ) );
		props.put( "x", new PropMetadata( "x", "float64", false, "micrometer", null, null ) );
		props.put( "y", new PropMetadata( "y", "float64", false, "micrometer", null, null ) );
		final MeshMetadata mesh = new MeshMetadata( "mesh_vertices", "mesh_triangles", null, null );
		props.put( "mesh_vertices", new PropMetadata( "mesh_vertices", "float32", true, null, null, null ) );
		props.put( "mesh_triangles", new PropMetadata( "mesh_triangles", "int64", true, null, null, null ) );

		final GeffMetadata built = GeffMetadata.builder( GeffMetadata.SPEC_VERSION, true )
				.axes( axes )
				.nodeProps( props )
				.mesh( mesh )
				.build();

		final GeffMetadata manual = new GeffMetadata( GeffMetadata.SPEC_VERSION, true );
		manual.setGeffAxes( axes );
		manual.setNodePropsMetadata( props );
		manual.setMesh( mesh );
		/*
		 * The builder normalizes the required property-manifest maps to empty
		 * maps when unset, matching what a write-read round trip produces; the
		 * setter-built instance keeps them null unless set explicitly.
		 */
		manual.setEdgePropsMetadata( new LinkedHashMap<>() );

		assertEquals( manual, built );
		assertEquals( GeffMetadata.SPEC_VERSION, built.getGeffVersion() );
		assertTrue( built.isDirected() );
	}

	@Test
	@DisplayName( "mesh cross-check: manifest is checked at build(), in any setter order" )
	void testMeshCrossCheckAtBuild()
	{
		final List< GeffAxis > axes = List.of(
				new GeffAxis( "x", GeffAxis.TYPE_SPACE, GeffAxis.UNIT_MICROMETER ),
				new GeffAxis( "y", GeffAxis.TYPE_SPACE, GeffAxis.UNIT_MICROMETER ),
				new GeffAxis( "z", GeffAxis.TYPE_SPACE, GeffAxis.UNIT_MICROMETER ) );
		final MeshMetadata mesh = new MeshMetadata( "mesh_vertices", "mesh_triangles", null, null );

		// Mesh declared, but its properties are not in the manifest: build()
		// must fail, even though mesh was set before the axes and the
		// manifest (setter-order tolerance).
		final GeffMetadata.Builder bad = GeffMetadata.builder( GeffMetadata.SPEC_VERSION, false )
				.mesh( mesh )
				.axes( axes );
		assertThrows( IllegalArgumentException.class, bad::build );

		// Now with the mesh properties declared: build() must succeed.
		bad.nodeProps( Map.of(
				"mesh_vertices", new PropMetadata( "mesh_vertices", "float32", true, null, null, null ),
				"mesh_triangles", new PropMetadata( "mesh_triangles", "int64", true, null, null, null ) ) );
		assertFalse( bad.build().isDirected() );
	}

	@Test
	@DisplayName( "mesh cross-check: vertex_axes must match the spatial axes, enforced at build()" )
	void testMeshVertexAxesCrossCheckAtBuild()
	{
		final List< GeffAxis > axes = List.of(
				new GeffAxis( "x", GeffAxis.TYPE_SPACE, GeffAxis.UNIT_MICROMETER ),
				new GeffAxis( "y", GeffAxis.TYPE_SPACE, GeffAxis.UNIT_MICROMETER ) );
		final MeshMetadata mesh = new MeshMetadata( "mesh_vertices", "mesh_triangles", null, null );
		mesh.setVertexAxes( List.of( "x", "y", "z" ) );

		final GeffMetadata.Builder builder = GeffMetadata.builder( GeffMetadata.SPEC_VERSION, true )
				.axes( axes )
				.nodeProps( Map.of(
						"mesh_vertices", new PropMetadata( "mesh_vertices", "float32", true, null, null, null ),
						"mesh_triangles", new PropMetadata( "mesh_triangles", "int64", true, null, null, null ) ) )
				.mesh( mesh );
		// vertex_axes names 3 axes, but only 2 spatial axes are declared.
		assertThrows( IllegalArgumentException.class, builder::build );

		// With a matching axis set: build() succeeds.
		final GeffMetadata.Builder ok = GeffMetadata.builder( GeffMetadata.SPEC_VERSION, true )
				.axes( List.of(
						new GeffAxis( "x", GeffAxis.TYPE_SPACE, GeffAxis.UNIT_MICROMETER ),
						new GeffAxis( "y", GeffAxis.TYPE_SPACE, GeffAxis.UNIT_MICROMETER ),
						new GeffAxis( "z", GeffAxis.TYPE_SPACE, GeffAxis.UNIT_MICROMETER ) ) )
				.nodeProps( Map.of(
						"mesh_vertices", new PropMetadata( "mesh_vertices", "float32", true, null, null, null ),
						"mesh_triangles", new PropMetadata( "mesh_triangles", "int64", true, null, null, null ) ) )
				.mesh( mesh );
		assertTrue( ok.build().isDirected() );
	}

	@Test
	@DisplayName( "invalid axis declarations are rejected at build()" )
	void testAxisSelfValidation()
	{
		final GeffMetadata.Builder builder = GeffMetadata.builder( GeffMetadata.SPEC_VERSION, false )
				.axes( new GeffAxis( "x", "not-a-type", null ) );
		assertThrows( IllegalArgumentException.class, builder::build );
	}
}
