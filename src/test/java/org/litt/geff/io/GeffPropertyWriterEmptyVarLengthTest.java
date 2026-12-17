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

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Supplier;

import org.janelia.saalfeldlab.n5.N5Writer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.litt.geff.GeffMetadata;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.Maybe.MaybeString;
import org.litt.geff.props.Suppliers;

/**
 * Test writing empty properties.
 */
public class GeffPropertyWriterEmptyVarLengthTest
{

	@Test
	@DisplayName( "Writing an all-empty string property does not throw" )
	void testAllEmptyVarLengthStrings( @TempDir final Path tempDir ) throws IOException, org.litt.geff.GeffException
	{
		// Every name is the empty string.
		final List< String > names = List.of( "", "", "", "" );

		final long[] counter = { 0 };
		final org.litt.geff.props.FunctionTypes.ToStringFunction< String > nameAccessor = o -> o;
		final GeffProperties props = new GeffPropertyWriter<>( names, ElementType.NODE )
				.id( ( java.util.function.ToLongFunction< String > ) o -> counter[ 0 ]++, "<u8" )
				.add( "name", nameAccessor )
				.createGeffProperties();

		final String geffPath = tempDir.resolve( "empty_names.geff" ).toString();
		try (final N5Writer n5 = IoUtils.createZarrWriter( geffPath ))
		{
			assertDoesNotThrow( () -> PropertyWriter.writeProperties( n5, props, null, 0, null ) );
		}

		// The metadata must still be writable (and the reader must find it).
		// Property discovery on read is driven by the node_props_metadata
		// attribute, which the writer does not write: it must be registered
		// here, as a client would. Strings are written as a spec-compliant
		// string dataset: dtype "str", not var-length.
		final GeffMetadata metadata = new GeffMetadata( "1.3", false );
		metadata.setNodePropsMetadata( java.util.Map.of( "name",
				new org.litt.geff.PropMetadata( "name", "str", false, null, null, null ) ) );
		GeffMetadata.writeToZarr( metadata, geffPath );
		final GeffMetadata read = GeffMetadata.readFromZarr( geffPath );
		assertEquals( "1.3", read.getGeffVersion() );

		// The values must round-trip as empty strings.
		final GeffProperties readProps = PropertyReader.loadProperties( IoUtils.openZarrReader( geffPath ), ElementType.NODE );
		final Supplier< MaybeString > supplier = Suppliers.asMaybeStringSupplier( readProps.property( "name" ) );
		for ( int i = 0; i < names.size(); i++ )
		{
			readProps.property( "name" ).elementIndex().set( i );
			assertEquals( "", supplier.get().get(), "Round-trip mismatch at element " + i );
		}
	}
}
