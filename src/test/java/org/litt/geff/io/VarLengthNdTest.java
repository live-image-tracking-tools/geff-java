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

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;
import java.util.stream.IntStream;

import org.janelia.saalfeldlab.n5.DatasetAttributes;
import org.janelia.saalfeldlab.n5.N5Reader;
import org.janelia.saalfeldlab.n5.N5Writer;
import org.janelia.saalfeldlab.n5.imglib2.N5Utils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.litt.geff.props.ElementIndex;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.FunctionTypes.ToDoubleArrayFunction;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.GeffProperty;
import org.litt.geff.props.Maybe.MaybeDoubleArray;
import org.litt.geff.props.Suppliers;

import net.imglib2.RandomAccessibleInterval;
import net.imglib2.type.numeric.integer.UnsignedLongType;
import net.imglib2.type.numeric.real.DoubleType;
import net.imglib2.util.Intervals;

/**
 * Test that we can actually write and read a 2D var-length property. This is
 * important for node shapes like polygons and meshes.
 */
public class VarLengthNdTest
{
	// 2D polygons with 3, 5 and 2 points, flat interleaved XY.
	private static final double[][] POLY = {
			{ 0, 0, 1, 0, 1, 1 },
			{ 0, 0, 1, 0, 1, 1, 2, 1, 2, 0 },
			{ 4, 4, 5, 5 }, // 2 points in a polygon, lol, but ok.
			{ 3, 8 }, // 1 point in a polygon, lol too, but ok too.
			{} }; // what about a polygon with 0 points?

	record Node( int id, double[] flat, boolean missing )
	{}

	private static final ToLongFunction< Node > id = n -> n.id;

	private static final ToDoubleArrayFunction< Node > poly = n -> n.flat;

	private static final org.litt.geff.props.FunctionTypes.ToLongArrayFunction< Node > dims = n -> new long[] { n.flat.length / 2, 2 };

	@Test
	@DisplayName( "2D var-length write: values rows are [offset, n_points, 2]; data is flat interleaved" )
	void testWriteLayout( @TempDir final Path dir ) throws IOException
	{
		final String path = dir.resolve( "layout.geff" ).toString();
		try (final N5Writer n5 = IoUtils.createZarrWriter( path ))
		{
			new GeffPropertyWriter<>( nodes(), ElementType.NODE )
					.id( id, "<u8" )
					.add( "polygon", poly, 2, dims )
					.write( n5, null, 0 );
		}

		final N5Reader n5 = IoUtils.openZarrReader( path );
		// N5 dims are zarr dims reversed: zarr (N, 3) -> N5 (3, N).
		final RandomAccessibleInterval< UnsignedLongType > values = N5Utils.open( n5, "nodes/props/polygon/values" );
		assertEquals( 2, values.numDimensions() );
		assertEquals( 3, values.dimension( 0 ) ); // offset + 2 shape columns
		assertEquals( nodes().size(), values.dimension( 1 ) ); // N nodes

		// Each present node's row is [offset, n_points, 2] with cumulative
		// offsets; a missing node keeps an all-zero dummy row.
		long total = 0;
		for ( int i = 0; i < nodes().size(); i++ )
		{
			final Node node = nodes().get( i );
			if ( node.missing() )
			{
				for ( int c = 0; c < 3; c++ )
					assertEquals( 0, values.randomAccess().setPositionAndGet( c, i ).get(),
							"dummy row of missing node " + i );
			}
			else
			{
				assertEquals( total, values.randomAccess().setPositionAndGet( 0, i ).get(), "offset of node " + i );
				assertEquals( node.flat().length / 2, values.randomAccess().setPositionAndGet( 1, i ).get(), "n_points of node " + i );
				assertEquals( 2, values.randomAccess().setPositionAndGet( 2, i ).get(), "n_dims of node " + i );
				total += node.flat().length;
			}
		}

		// data is the flat interleaved concatenation of all present entries.
		final RandomAccessibleInterval< DoubleType > data = N5Utils.open( n5, "nodes/props/polygon/data" );
		assertEquals( total, Intervals.numElements( data ) );
		final double[] expectedData = new double[ ( int ) total ];
		int pos = 0;
		for ( final Node node : nodes() )
			if ( !node.missing() )
				for ( final double v : node.flat() )
					expectedData[ pos++ ] = v;
		assertArrayEquals( expectedData, flat( data, 0, ( int ) total ), 1e-12 );
	}

	@Test
	@DisplayName( "2D var-length read: suppliers deliver flat interleaved arrays per node" )
	void testRead( @TempDir final Path dir ) throws IOException
	{
		final String path = dir.resolve( "read.geff" ).toString();
		write( path, nodes() );

		final N5Reader n5 = IoUtils.openZarrReader( path );
		final ElementIndex index = new ElementIndex();
		final GeffProperty< DoubleType > polygon = PropertyReader.loadVarLengthProperty( n5, "polygon", index,
				"nodes/props/polygon/values", null, "nodes/props/polygon/data" );
		final Supplier< double[] > supplier = Suppliers.asDoubleArraySupplier( polygon );
		for ( int i = 0; i < POLY.length; i++ )
		{
			index.set( i );
			assertArrayEquals( POLY[ i ], supplier.get(), 1e-12, "node " + i );
		}
	}

	/*
	 * Try to test against the dimension order of imbli2 vs python.
	 */
	@Test
	@DisplayName( "2D var-length positional access: values() is an imglib2 array, dim 0 = coords (fastest), dim 1 = points" )
	void testPositionalAccess( @TempDir final Path dir ) throws IOException
	{
		final String path = dir.resolve( "positional.geff" ).toString();
		write( path, nodes() );

		final N5Reader n5 = IoUtils.openZarrReader( path );
		final ElementIndex index = new ElementIndex();
		final GeffProperty< DoubleType > polygon = PropertyReader.loadVarLengthProperty( n5, "polygon", index,
				"nodes/props/polygon/values", null, "nodes/props/polygon/data" );

		for ( int i = 0; i < POLY.length; i++ )
		{
			index.set( i );
			final int nPoints = POLY[ i ].length / 2;
			// imglib2 dims: dim 0 = the 2 coordinates (fastest), dim 1 = the points.
			assertEquals( 2, polygon.values().dimension( 0 ), "n_dims of node " + i );
			assertEquals( nPoints, polygon.values().dimension( 1 ), "n_points of node " + i );
			// POLY[i] is flat interleaved: POLY[i][2*p + c] is point p, coordinate c.
			// Positional access must retrieve exactly that element, via getAt(c, p)
			// (imglib2 order) as well as via a RandomAccess.
			for ( int p = 0; p < nPoints; p++ )
			{
				for ( int c = 0; c < 2; c++ )
				{
					final double expected = POLY[ i ][ 2 * p + c ];
					assertEquals( expected, polygon.getAt( c, p ).get(), 1e-12, "getAt(c=" + c + ", p=" + p + ") of node " + i );
					assertEquals( expected, polygon.values().randomAccess().setPositionAndGet( c, p ).get(), 1e-12, "RA(c=" + c + ", p=" + p + ") of node " + i );
				}
			}
		}
	}

	@Test
	@DisplayName( "2D var-length with missing entries: missing flag set, dummy values row, present data intact" )
	void testMissing( @TempDir final Path dir ) throws IOException
	{
		final String path = dir.resolve( "missing.geff" ).toString();
		write( path, List.of( new Node( 0, POLY[ 0 ], false ), new Node( 1, null, true ), new Node( 2, POLY[ 1 ], false ) ) );

		final N5Reader n5 = IoUtils.openZarrReader( path );
		final ElementIndex index = new ElementIndex();
		final GeffProperty< DoubleType > polygon = PropertyReader.loadVarLengthProperty( n5, "polygon", index,
				"nodes/props/polygon/values", "nodes/props/polygon/missing", "nodes/props/polygon/data" );
		final Supplier< MaybeDoubleArray > supplier = Suppliers.asMaybeDoubleArraySupplier( polygon );

		index.set( 0 );
		assertArrayEquals( POLY[ 0 ], supplier.get().get(), 1e-12 );
		index.set( 1 );
		assertEquals( false, supplier.get().isPresent() );
		// dummy values row for the missing node: all zeros
		final RandomAccessibleInterval< UnsignedLongType > values = N5Utils.open( n5, "nodes/props/polygon/values" );
		for ( int c = 0; c < 3; c++ )
			assertEquals( 0, values.randomAccess().setPositionAndGet( c, 1 ).get() );
		index.set( 2 );
		assertArrayEquals( POLY[ 1 ], supplier.get().get(), 1e-12 );
	}

	@Test
	@DisplayName( "All-present var-length property: the missing mask is not written" )
	void testAllPresentDropsMask( @TempDir final Path dir ) throws IOException
	{
		final String path = dir.resolve( "allpresent.geff" ).toString();
		// Only the POLY entries, all present: no null accessor result.
		write( path, IntStream.range( 0, POLY.length ).mapToObj( i -> new Node( i, POLY[ i ], false ) ).toList() );

		try (final N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			// The mask is dropped: the property is written as plain.
			assertFalse( n5.exists( "nodes/props/polygon/missing" ) );
			final ElementIndex index = new ElementIndex();
			final GeffProperty< DoubleType > polygon = PropertyReader.loadVarLengthProperty( n5, "polygon", index,
					"nodes/props/polygon/values", null, "nodes/props/polygon/data" );
			assertFalse( polygon.isOptional() );
		}
	}

	@Test
	@DisplayName( "Empty graph with a 2D var-length property: write does not throw, values is zero-length" )
	void testEmpty( @TempDir final Path dir ) throws IOException
	{
		final String path = dir.resolve( "empty.geff" ).toString();
		assertDoesNotThrow( () -> write( path, List.of() ) );

		try (final N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			final DatasetAttributes attrs = n5.getDatasetAttributes( "nodes/props/polygon/values" );
			assertEquals( 2, attrs.getDimensions().length );
			assertEquals( 0, Intervals.numElements( attrs.getDimensions() ) );
		}
	}

	// ---------------------------------------------------------------------

	private static List< Node > nodes()
	{
		final int nPolys = POLY.length;
		final List< Node > nodes = new ArrayList<>( nPolys );
		for ( int i = 0; i < nPolys; i++ )
			nodes.add( new Node( i, POLY[ i ], false ) );
		// Add a missing node to test the missing flag: a null array means
		// the property is missing for that element (the dims function is not
		// called for it).
		nodes.add( new Node( nPolys, null, true ) );
		return nodes;
	}

	private static void write( final String path, final List< Node > nodes ) throws IOException
	{
		final GeffProperties props = new GeffPropertyWriter<>( nodes, ElementType.NODE )
				.id( id, "<u8" )
				.add( "polygon", poly, 2, dims )
				.createGeffProperties();
		try (final N5Writer n5 = IoUtils.createZarrWriter( path ))
		{
			PropertyWriter.writeProperties( n5, props, null, 0, null );
		}
	}

	private static double[] flat( final RandomAccessibleInterval< DoubleType > data, final int from, final int len )
	{
		final double[] out = new double[ len ];
		for ( int i = 0; i < len; i++ )
			out[ i ] = data.randomAccess().setPositionAndGet( from + i ).get();
		return out;
	}
}
