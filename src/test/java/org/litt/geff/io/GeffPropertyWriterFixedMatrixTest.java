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

import java.nio.file.Path;
import java.util.List;
import java.util.function.ToLongFunction;

import org.janelia.saalfeldlab.n5.N5Reader;
import org.janelia.saalfeldlab.n5.N5Writer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.litt.geff.GeffException;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.GeffProperty;

import net.imglib2.type.numeric.real.DoubleType;

/**
 * Tests for the fixed-length n-dimensional (matrix) accessors, introduced for
 * the ellipsoid shape: a (d, d) covariance matrix per element, stored as a
 * plain (N, d, d) Zarr array, with nullable accessors for missing entries.
 */
public class GeffPropertyWriterFixedMatrixTest
{

	record N( int id, double[] covariance )
	{}

	private String write( final Path dir, final String name, final List< N > nodes ) throws GeffException
	{
		final String path = dir.resolve( name ).toString();
		final GeffPropertyWriter< N > writer = new GeffPropertyWriter<>( nodes, ElementType.NODE )
				.id( ( ToLongFunction< N > ) n -> n.id(), "<u8" )
				.add( "covariance3d", N::covariance, new long[] { 3, 3 } );
		try (N5Writer n5 = IoUtils.createZarrWriter( path ))
		{
			writer.write( n5, null, 0 );
			writer.newMetadataBuilder().build().write( n5 );
		}
		return path;
	}

	@Test
	@DisplayName( "Fixed (3,3) matrix round-trips; on-disk values array is (N,3,3)" )
	void testMatrixRoundTrip( @TempDir final Path dir ) throws GeffException
	{
		final String path = write( dir, "matrix.zarr", List.of(
				new N( 0, new double[] { 1., 0., 0., 0., 4., 0., 0., 0., 0.25 } ),
				new N( 1, new double[] { 2.5, -1.5, 0., -1.5, 2.5, 0., 0., 0., 1. } ) ) );

		try (N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			final GeffProperties props = PropertyReader.loadProperties( n5, ElementType.NODE );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< DoubleType > covariance = ( GeffProperty< DoubleType > ) ( GeffProperty< ? > ) props.property( "covariance3d" );
			assertEquals( 2, covariance.numDimensions(), "the per-element value is a matrix" );
			assertFalse( covariance.isOptional(), "all-present property must not be optional" );

			props.elementIndex().set( 1 );
			// imglib2 dimensions are the numpy ones reversed: dimension 0 is
			// the matrix column, dimension 1 the row.
			assertEquals( 2.5, covariance.getAt( 0, 0 ).get(), 0. );
			assertEquals( -1.5, covariance.getAt( 0, 1 ).get(), 0. );
			assertEquals( -1.5, covariance.getAt( 1, 0 ).get(), 0. );
			assertEquals( 2.5, covariance.getAt( 1, 1 ).get(), 0. );
			assertEquals( 1., covariance.getAt( 2, 2 ).get(), 0. );
		}
	}

	@Test
	@DisplayName( "Null covariance marks the element missing; it loads back as empty" )
	void testMissingMatrix( @TempDir final Path dir ) throws GeffException
	{
		final String path = write( dir, "missing-matrix.zarr", List.of(
				new N( 0, new double[] { 1., 0., 0., 0., 1., 0., 0., 0., 1. } ),
				new N( 1, null ) ) );

		try (N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			final GeffProperties props = PropertyReader.loadProperties( n5, ElementType.NODE );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< DoubleType > covariance = ( GeffProperty< DoubleType > ) ( GeffProperty< ? > ) props.property( "covariance3d" );
			assertTrue( covariance.isOptional(), "a null entry makes the property optional" );

			props.elementIndex().set( 0 );
			assertFalse( covariance.isMissing(), "element 0 has a covariance" );
			props.elementIndex().set( 1 );
			assertTrue( covariance.isMissing(), "element 1 covariance is missing" );
		}
	}
}
