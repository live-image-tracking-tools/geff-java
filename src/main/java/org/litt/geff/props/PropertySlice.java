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

import net.imglib2.Cursor;
import net.imglib2.Interval;
import net.imglib2.Point;
import net.imglib2.RandomAccess;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.util.Intervals;
import net.imglib2.view.IntervalView;
import net.imglib2.view.Views;

final class PropertySlice< T > implements RandomAccessibleInterval< T >
{

	private final RandomAccessibleInterval< T > delegate;

	private final ElementIndex elementIndex;

	private final int n;

	PropertySlice( final RandomAccessibleInterval< T > parent, final ElementIndex elementIndex )
	{
		n = parent.numDimensions() - 1;
		delegate = parent;
		this.elementIndex = elementIndex;
	}

	private PropertySlice( final PropertySlice< T > slice )
	{
		delegate = slice.delegate;
		elementIndex = new ElementIndex();
		elementIndex.set( slice.elementIndex.get() );
		n = slice.n;
	}

	public PropertySlice< T > copy()
	{
		return new PropertySlice<>( this );
	}

	@Override
	public int numDimensions()
	{
		return n;
	}

	@Override
	public RandomAccess< T > randomAccess()
	{
		return new RA<>( delegate.randomAccess(), elementIndex.slicePos );
	}

	@Override
	public RandomAccess< T > randomAccess( final Interval interval )
	{
		final Interval i = Intervals.addDimension( interval, 0, delegate.max( n ) );
		return new RA<>( delegate.randomAccess( i ), elementIndex.slicePos );
	}

	@Override
	public long min( final int d )
	{
		if ( d < 0 || d >= n )
			throw new IndexOutOfBoundsException( "Property slice has " + n + " dimensions; got " + d );
		return delegate.min( d );
	}

	@Override
	public long max( final int d )
	{
		if ( d < 0 || d >= n )
			throw new IndexOutOfBoundsException( "Property slice has " + n + " dimensions; got " + d );
		return delegate.max( d );
	}

	/**
	 * A slice is iterable like any other interval, BUT with two special cases
	 * for scalar properties, whose slice is a 0-dimensional interval: the
	 * default imglib2 cursor (RandomAccessibleIntervalCursor) cannot handle
	 * 0-dimensional intervals. For 0-dimensional slices, iterate the single
	 * value through a one-element view of the delegate at the element position
	 * instead. For higher-dimensional slices, the default cursor and size work
	 * as-is.
	 */
	@Override
	public Cursor< T > cursor()
	{
		if ( n != 0 )
			return RandomAccessibleInterval.super.cursor();
		final long[] pos = { elementIndex.slicePos[ 0 ] };
		final IntervalView< T > single = Views.interval( delegate, pos, pos );
		return single.cursor();
	}

	@Override
	public Cursor< T > localizingCursor()
	{
		return cursor();
	}

	@Override
	public long size()
	{
		if ( n == 0 )
			return 1;
		return RandomAccessibleInterval.super.size();
	}

	private static class RA< T > extends Point implements RandomAccess< T >
	{
		private final RandomAccess< T > delegateAccess;

		private final long[] delegatePos;

		private final long[] slicePos;

		private RA( final RandomAccess< T > delegateAccess, final long[] slicePos )
		{
			super( delegateAccess.numDimensions() - 1 );
			this.delegateAccess = delegateAccess;
			this.delegatePos = new long[ delegateAccess.numDimensions() ];
			this.slicePos = slicePos;
		}

		@Override
		public T get()
		{
			System.arraycopy( position, 0, delegatePos, 0, position.length );
			delegatePos[ position.length ] = slicePos[ 0 ];
			return delegateAccess.setPositionAndGet( delegatePos );
		}

		@Override
		public RandomAccess< T > copy()
		{
			return new RA<>( delegateAccess.copy(), slicePos );
		}
	}
}
