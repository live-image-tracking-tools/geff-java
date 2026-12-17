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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Supplier;

import org.janelia.saalfeldlab.n5.N5Reader;
import org.janelia.saalfeldlab.n5.N5Writer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.litt.geff.GeffException;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.Maybe;
import org.litt.geff.props.Suppliers;

/**
 * Tests for the nullable boxed scalar accessors: a {@code null} return value
 * is recorded as a missing value, and the {@code missing} mask is written
 * only when at least one value is null.
 */
public class GeffPropertyWriterNullableScalarTest
{

	record N( int id, Double radius, Integer count )
	{}

	private String write( final Path dir, final String name, final List< N > nodes ) throws GeffException
	{
		final String path = dir.resolve( name ).toString();
		final GeffPropertyWriter< N > writer = new GeffPropertyWriter<>( nodes, ElementType.NODE )
				.id( ( java.util.function.ToLongFunction< N > ) n -> n.id(), "<u8" )
				.add( "radius", N::radius )
				.add( "count", N::count );
		try (N5Writer n5 = IoUtils.createZarrWriter( path ))
		{
			writer.write( n5, null, 0 );
			writer.newMetadataBuilder().build().write( n5 );
		}
		return path;
	}

	@Test
	@DisplayName( "Null values produce a missing mask; values read back as Maybe" )
	void testMissingMask( @TempDir final Path dir ) throws GeffException
	{
		final String path = write( dir, "missing.zarr", List.of(
				new N( 0, 1.5, 3 ),
				new N( 1, null, null ),
				new N( 2, 0.7, 5 ) ) );

		try (N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			final GeffProperties props = PropertyReader.loadProperties( n5, ElementType.NODE );
			assertTrue( props.property( "radius" ).isOptional(), "radius must be optional" );
			assertTrue( props.property( "count" ).isOptional(), "count must be optional" );

			final Supplier< Maybe.MaybeDouble > radius = Suppliers.asMaybeDoubleSupplier( props.property( "radius" ) );
			props.elementIndex().set( 0 );
			assertTrue( radius.get().isPresent() );
			assertDoesNotThrow( () -> radius.get().get() );
			props.elementIndex().set( 1 );
			assertFalse( radius.get().isPresent() );
			props.elementIndex().set( 2 );
			assertTrue( radius.get().isPresent() );
		}
	}

	@Test
	@DisplayName( "No null values: the property is not optional and no mask exists" )
	void testAllPresent( @TempDir final Path dir ) throws GeffException
	{
		final String path = write( dir, "present.zarr", List.of(
				new N( 0, 1.5, 3 ),
				new N( 1, 2.5, 4 ),
				new N( 2, 0.7, 5 ) ) );

		try (N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			final GeffProperties props = PropertyReader.loadProperties( n5, ElementType.NODE );
			assertFalse( props.property( "radius" ).isOptional(), "all-present property must not be optional" );
			assertFalse( props.property( "count" ).isOptional(), "all-present property must not be optional" );
		}
	}
}
