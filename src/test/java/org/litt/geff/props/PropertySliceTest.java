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
package org.litt.geff.props;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import net.imglib2.Cursor;
import net.imglib2.img.array.ArrayImgs;
import net.imglib2.type.numeric.real.DoubleType;
import net.imglib2.type.numeric.real.FloatType;

/**
 * Test that a {@link PropertySlice} is iterable for every per-element
 * dimensionality. In particular, a 0-dimensional slice (a scalar property) must
 * yield exactly one value: the default imglib2 cursor
 * (RandomAccessibleIntervalCursor) cannot handle 0-dimensional intervals and
 * throws an ArrayIndexOutOfBoundsException, so PropertySlice provides its own
 * cursor for that case.
 */
public class PropertySliceTest
{

	@Test
	void scalarSliceYieldsOneValue()
	{
		// values array (E,) with E = 3; element dim last (imglib2 order).
		final ElementIndex index = new ElementIndex();
		final PropertySlice< DoubleType > slice = new PropertySlice<>( ArrayImgs.doubles( new double[] { 0., 1., 2. }, new long[] { 3 } ), index );

		final List< Double > seen = new ArrayList<>();
		index.set( 1 ); // slice of element 1
		final Cursor< DoubleType > cursor = slice.cursor();
		while ( cursor.hasNext() )
		{
			cursor.fwd();
			seen.add( cursor.get().get() );
		}
		assertEquals( List.of( 1.0 ), seen );
		assertEquals( 1, slice.size() );
	}

	@Test
	void scalarSliceFollowsElementIndex()
	{
		final ElementIndex index = new ElementIndex();
		final PropertySlice< DoubleType > slice = new PropertySlice<>( ArrayImgs.doubles( new double[] { 0., 1., 2. }, new long[] { 3 } ), index );
		for ( int i = 0; i < 3; ++i )
		{
			index.set( i );
			final Cursor< DoubleType > cursor = slice.cursor();
			assertTrue( cursor.hasNext() );
			cursor.fwd();
			assertEquals( i, cursor.get().get(), 0. );
			assertFalse( cursor.hasNext() );
		}
	}

	@Test
	void vectorSliceYieldsAllComponents()
	{
		// values array (d, E) = (2, 3): two components per element, imglib2
		// order (element dim last).
		final ElementIndex index = new ElementIndex();
		final PropertySlice< DoubleType > slice = new PropertySlice<>( ArrayImgs.doubles( new double[] { 10., 11., 12., 13., 14., 15. }, new long[] { 2, 3 } ), index );

		index.set( 0 );
		final List< Double > seen = new ArrayList<>();
		final Cursor< DoubleType > cursor = slice.cursor();
		while ( cursor.hasNext() )
		{
			cursor.fwd();
			seen.add( cursor.get().get() );
		}
		assertEquals( 2, seen.size() );
		assertEquals( 2, slice.size() );
	}

	@Test
	void scalarPropertySliceIsIterable()
	{
		// The GeffProperty-level test: values() of a scalar property is a
		// 0-dimensional PropertyRAI (not the PropertySlice itself), and its
		// cursor must yield exactly one value per element, live.
		final ElementIndex index = new ElementIndex();
		final FixedLengthProperty< DoubleType > property = new FixedLengthProperty<>( "x", ArrayImgs.doubles( new double[] { 1., 4., 7. }, new long[] { 3 } ), null, index );
		assertEquals( 1, property.values().size() );

		final List< Double > seen = new ArrayList<>();
		for ( int i = 0; i < property.numElements(); ++i )
		{
			property.elementIndex().set( i );
			final Cursor< DoubleType > cursor = property.values().cursor();
			while ( cursor.hasNext() )
			{
				cursor.fwd();
				seen.add( cursor.get().get() );
			}
		}
		assertEquals( List.of( 1.0, 4.0, 7.0 ), seen );
	}

	@Test
	void vectorPropertySliceIsIterable()
	{
		// A vector property: values() is a 1-dimensional interval, and its
		// default cursor iterates the components of the current element.
		final ElementIndex index = new ElementIndex();
		final FixedLengthProperty< DoubleType > property = new FixedLengthProperty<>( "pos", ArrayImgs.doubles( new double[] { 1., 2., 3., 4., 5., 6. }, new long[] { 2, 3 } ), null, index );

		final List< Double > seen = new ArrayList<>();
		for ( int i = 0; i < property.numElements(); ++i )
		{
			property.elementIndex().set( i );
			final Cursor< DoubleType > cursor = property.values().cursor();
			while ( cursor.hasNext() )
			{
				cursor.fwd();
				seen.add( cursor.get().get() );
			}
		}
		assertEquals( List.of( 1.0, 2.0, 3.0, 4.0, 5.0, 6.0 ), seen );
	}

	@Test
	void convertedScalarPropertySliceIsIterable()
	{
		// ConvertedProperty wraps the values of the parent in another
		// PropertyRAI; its cursor must behave the same for the 0-dimensional
		// case.
		final ElementIndex index = new ElementIndex();
		final FixedLengthProperty< DoubleType > property = new FixedLengthProperty<>( "x", ArrayImgs.doubles( new double[] { 1., 4., 7. }, new long[] { 3 } ), null, index );
		final GeffProperty< FloatType > fx = property.convert( FloatType::new );

		final List< Float > seen = new ArrayList<>();
		for ( int i = 0; i < fx.numElements(); ++i )
		{
			fx.elementIndex().set( i );
			final Cursor< FloatType > cursor = fx.values().cursor();
			while ( cursor.hasNext() )
			{
				cursor.fwd();
				seen.add( cursor.get().get() );
			}
		}
		assertEquals( List.of( 1.0f, 4.0f, 7.0f ), seen );
	}
}
