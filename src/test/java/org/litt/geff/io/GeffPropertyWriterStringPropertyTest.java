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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.janelia.saalfeldlab.n5.N5Reader;
import org.janelia.saalfeldlab.n5.N5Writer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.litt.geff.GeffMetadata;
import org.litt.geff.PropMetadata;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.FunctionTypes.ToMaybeStringFunction;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.GeffProperty;
import org.litt.geff.props.Maybe.MaybeString;
import org.litt.geff.props.Suppliers;

/**
 * Round-trip tests for the spec-compliant string properties: a plain
 * {@code add(...)} of a string accessor writes a Zarr v3 {@code "string"}
 * dataset (the {@code vlen-utf8} codec), and the values round-trip through
 * {@link IoUtils#loadProperties}, including the missing mask of an optional
 * string property.
 */
public class GeffPropertyWriterStringPropertyTest
{

	record Cell( long id, String label )
	{}

	@Test
	@DisplayName( "A string property round-trips as a spec-compliant string dataset" )
	void testStringRoundTrip( @TempDir final Path dir ) throws IOException, Exception
	{
		// The empty string is a value, distinct from a missing element.
		final List< Cell > cells = List.of(
				new Cell( 0, "apical" ),
				new Cell( 1, "a much longer label with spaces" ),
				new Cell( 2, "" ) );

		final GeffPropertyWriter< Cell > writer = new GeffPropertyWriter<>( cells, ElementType.NODE )
				.id( ( java.util.function.ToLongFunction< Cell > ) Cell::id, "<u8" )
				.add( "label", Cell::label );
		final String path = dir.resolve( "labels.geff" ).toString();
		try (final N5Writer n5 = IoUtils.createZarrWriter( path ))
		{
			writer.write( n5, null, 0 );
			writer.newMetadataBuilder().build().write( n5 );
		}

		// The values dataset is a Zarr v3 string dataset: data_type
		// "string", exactly one "vlen-utf8" codec, empty-string fill value.
		final String zarrJson = Files.readString( Path.of( path, "nodes/props/label/values/zarr.json" ) );
		assertTrue( zarrJson.contains( "\"data_type\":\"string\"" ), zarrJson );
		assertTrue( zarrJson.contains( "\"name\":\"vlen-utf8\"" ), zarrJson );
		assertTrue( zarrJson.contains( "\"fill_value\":\"\"" ), zarrJson );

		// The manifest reports the property as a string, not var-length.
		final GeffMetadata metadata = GeffMetadata.readFromZarr( path );
		assertEquals( new PropMetadata( "label", "str", false, null, null, null ), metadata.getNodePropsMetadata().get( "label" ) );

		// The values round-trip as strings.
		try (final N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			final GeffProperties props = PropertyReader.loadProperties( n5, ElementType.NODE );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< String > label = ( GeffProperty< String > ) ( GeffProperty< ? > ) props.property( "label" );
			assertFalse( label.isOptional() );
			assertFalse( label.isVarlength() );
			assertEquals( cells.size(), label.numElements() );
			for ( int i = 0; i < cells.size(); i++ )
			{
				label.elementIndex().set( i );
				assertEquals( cells.get( i ).label(), label.getAt(), "label mismatch at " + i );
				assertEquals( cells.get( i ).label(), Suppliers.asStringSupplier( label ).get() );
			}
		}
	}

	@Test
	@DisplayName( "An optional string property round-trips with its missing mask" )
	void testOptionalStringRoundTrip( @TempDir final Path dir ) throws IOException, Exception
	{
		// The empty Maybe marks element 1 as missing.
		final List< Cell > cells = List.of(
				new Cell( 0, "apical" ),
				new Cell( 1, null ),
				new Cell( 2, "basal" ) );

		final GeffPropertyWriter< Cell > writer = new GeffPropertyWriter<>( cells, ElementType.NODE )
				.id( ( java.util.function.ToLongFunction< Cell > ) Cell::id, "<u8" )
				.add( "label", ( ToMaybeStringFunction< Cell > ) o -> o.label() != null ? new MaybeString( o.label() ) : new MaybeString() );
		final String path = dir.resolve( "labels-optional.geff" ).toString();
		try (final N5Writer n5 = IoUtils.createZarrWriter( path ))
		{
			writer.write( n5, null, 0 );
			writer.newMetadataBuilder().build().write( n5 );
		}

		// The missing mask is written, and the values dataset stores the
		// empty string in its place.
		assertTrue( Files.exists( Path.of( path, "nodes/props/label/missing" ) ) );

		try (final N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			final GeffProperties props = PropertyReader.loadProperties( n5, ElementType.NODE );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< String > label = ( GeffProperty< String > ) ( GeffProperty< ? > ) props.property( "label" );
			assertTrue( label.isOptional() );
			assertTrue( label.isVarlength() == false );
			label.elementIndex().set( 0 );
			assertEquals( "apical", label.getAt() );
			assertFalse( label.isMissing() );
			label.elementIndex().set( 1 );
			assertTrue( label.isMissing() );
			label.elementIndex().set( 2 );
			assertEquals( "basal", label.getAt() );
			assertFalse( label.isMissing() );

			// The Maybe supplier gates on the mask.
			label.elementIndex().set( 1 );
			final MaybeString maybe = Suppliers.asMaybeStringSupplier( label ).get();
			assertFalse( maybe.isPresent() );
			label.elementIndex().set( 0 );
			assertEquals( "apical", Suppliers.asMaybeStringSupplier( label ).get().get() );
		}
	}

	@Test
	@DisplayName( "An optional string property without missing values round-trips as non-optional" )
	void testOptionalStringAllPresent( @TempDir final Path dir ) throws IOException, Exception
	{
		// A Maybe accessor, but no null: the property is declared optional by
		// its accessor type, yet no value is missing.
		final List< Cell > cells = List.of(
				new Cell( 0, "apical" ),
				new Cell( 1, "basal" ) );

		final GeffPropertyWriter< Cell > writer = new GeffPropertyWriter<>( cells, ElementType.NODE )
				.id( ( java.util.function.ToLongFunction< Cell > ) Cell::id, "<u8" )
				.add( "label", ( ToMaybeStringFunction< Cell > ) o -> new MaybeString( o.label() ) );
		final String path = dir.resolve( "labels-all-present.geff" ).toString();
		try (final N5Writer n5 = IoUtils.createZarrWriter( path ))
		{
			writer.write( n5, null, 0 );
			writer.newMetadataBuilder().build().write( n5 );
		}

		// No mask is written: the container is exactly that of a plain
		// string property.
		assertFalse( Files.exists( Path.of( path, "nodes/props/label/missing" ) ) );

		try (final N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			final GeffProperties props = PropertyReader.loadProperties( n5, ElementType.NODE );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< String > label = ( GeffProperty< String > ) ( GeffProperty< ? > ) props.property( "label" );
			assertFalse( label.isOptional(), "an all-present property must not be optional" );
			label.elementIndex().set( 0 );
			assertEquals( "apical", label.getAt() );
			label.elementIndex().set( 1 );
			assertEquals( "basal", label.getAt() );
		}
	}
}
