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
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Test class for the {@link RelatedObject} path resolution, following the
 * convention of the GEFF specification: related object paths are relative to
 * the geff directory, with POSIX-style separators.
 */
public class RelatedObjectTest
{

	@Test
	@DisplayName( "Bare path resolves inside the geff group (GEFFception)" )
	void testNestedPath()
	{
		final RelatedObject ro = new RelatedObject( "geff", "tracklet.geff" );
		assertEquals( "core.geff/tracklet.geff", ro.resolve( "core.geff" ) );
		assertEquals( "core.geff/tracklet.geff/lineage.geff",
				new RelatedObject( "geff", "lineage.geff" ).resolve( "core.geff/tracklet.geff" ) );
	}

	@Test
	@DisplayName( "Sibling path climbs out of the geff group" )
	void testSiblingPath()
	{
		final RelatedObject labels = new RelatedObject( "labels", "../segmentation/" );
		assertEquals( "segmentation", labels.resolve( "core.geff" ) );
		assertEquals( "raw", new RelatedObject( "image", "../raw/" ).resolve( "tracking_graph.geff" ) );
	}

	@Test
	@DisplayName( "At the container root, .. climbs above the container" )
	void testRootClimbsAbove()
	{
		final RelatedObject labels = new RelatedObject( "labels", "../segmentation/" );
		assertEquals( "../segmentation", labels.resolve( "/" ) );
		assertEquals( "../segmentation", labels.resolve( null ) );
		assertEquals( "../segmentation", labels.resolve( "" ) );
	}

	@Test
	@DisplayName( "Multiple .. segments and nested geff groups" )
	void testMultipleUpSegments()
	{
		final RelatedObject ro = new RelatedObject( "labels", "../../segmentation/" );
		assertEquals( "segmentation", ro.resolve( "core.geff/tracklet.geff" ) );
		assertEquals( "../segmentation", ro.resolve( "core.geff" ) );
	}

	@Test
	@DisplayName( "Noise segments are normalized" )
	void testNormalization()
	{
		final RelatedObject ro = new RelatedObject( "geff", "./tracklet.geff" );
		assertEquals( "core.geff/tracklet.geff", ro.resolve( "/core.geff/" ) );
		assertEquals( "core.geff/tracklet.geff", ro.resolve( "./core.geff" ) );
	}

	@Test
	@DisplayName( "Null or empty path resolves to null" )
	void testNullPath()
	{
		assertNull( new RelatedObject( "image", null ).resolve( "core.geff" ) );
		assertNull( new RelatedObject( "image", "" ).resolve( "core.geff" ) );
	}

	@Test
	@DisplayName( "Static factories build the right type and fields" )
	void testStaticFactories()
	{
		final RelatedObject labels = RelatedObject.labels( "../segmentation/", "seg_id" );
		assertTrue( labels.isLabels() );
		assertEquals( "seg_id", labels.getNodeProp() );

		final RelatedObject image = RelatedObject.image( "../raw/" );
		assertTrue( image.isImage() );
		assertNull( image.getNodeProp() );

		final RelatedObject geffNoMapping = RelatedObject.geff( "lineage.geff" );
		assertTrue( geffNoMapping.isGeff() );
		assertNull( geffNoMapping.getNodeProp() );

		final RelatedObject geff = RelatedObject.geff( "tracklet.geff", "tracklet_id" );
		assertTrue( geff.isGeff() );
		assertEquals( "tracklet_id", geff.getNodeProp() );
	}

	@Test
	@DisplayName( "Type predicates and constants match the RelatedObjects factories" )
	void testTypePredicates()
	{
		assertTrue( new RelatedObject( RelatedObject.TYPE_LABELS, "../segmentation/" ).isLabels() );
		assertTrue( new RelatedObject( RelatedObject.TYPE_IMAGE, "../raw/" ).isImage() );
		assertTrue( new RelatedObject( RelatedObject.TYPE_GEFF, "lineage.geff" ).isGeff() );

		final RelatedObject other = new RelatedObject( "my-object", "elsewhere/" );
		assertFalse( other.isLabels() );
		assertFalse( other.isImage() );
		assertFalse( other.isGeff() );

		final RelatedObjects objects = new RelatedObjects()
				.image( "../raw/" )
				.labels( "../segmentation/", "seg_id" )
				.geff( "lineage.geff", "tracklet_id" );
		assertTrue( objects.getObjects().get( 0 ).isImage() );
		assertTrue( objects.getObjects().get( 1 ).isLabels() );
		assertTrue( objects.getObjects().get( 2 ).isGeff() );
	}

	@Test
	@DisplayName( "Type and path are required by the schema" )
	void testValidateRequiredFields()
	{
		final RelatedObject noType = new RelatedObject( null, "segmentation/" );
		assertThrows( IllegalArgumentException.class, noType::validate );

		final RelatedObject noPath = new RelatedObject( "labels", null );
		assertThrows( IllegalArgumentException.class, noPath::validate );

		final RelatedObject emptyPath = new RelatedObject( "labels", "  " );
		assertThrows( IllegalArgumentException.class, emptyPath::validate );

		assertDoesNotThrow( () -> new RelatedObject( "labels", "../segmentation/" ).validate() );
	}

	@Test
	@DisplayName( "node_prop is meaningless on images, fine on labels and geff" )
	void testValidateNodeProp()
	{
		assertThrows( IllegalArgumentException.class,
				() -> new RelatedObject( "image", "../raw/", "seg_id" ).validate() );

		assertDoesNotThrow( () -> new RelatedObject( "labels", "../segmentation/", "seg_id" ).validate() );
		assertDoesNotThrow( () -> new RelatedObject( "geff", "lineage.geff", "tracklet_id" ).validate() );
		// The schema does not require a node_prop: a nested geff without a
		// mapping is allowed.
		assertDoesNotThrow( () -> new RelatedObject( "geff", "lineage.geff" ).validate() );
		// Unknown, application-defined types are tolerated with a node_prop.
		assertDoesNotThrow( () -> new RelatedObject( "my-object", "elsewhere/", "some_prop" ).validate() );
	}
}
