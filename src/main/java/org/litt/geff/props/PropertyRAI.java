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

import java.util.Arrays;
import java.util.function.Supplier;

import net.imglib2.Cursor;
import net.imglib2.Dimensions;
import net.imglib2.Interval;
import net.imglib2.Positionable;
import net.imglib2.RandomAccess;
import net.imglib2.RandomAccessibleInterval;

/**
 * A {@code RandomAccessibleInterval} that always returns the same {@code
 * RandomAccess} instance (provided on construction) and forwards all
 * interval-related methods to a {@code Supplier<Dimensions>} (also provided on
 * construction).
 * <p>
 * For a scalar property, the values interval is 0-dimensional, which requires
 * special handling for iteration. Higher-dimensional values iterate with the
 * default cursor.
 */
class PropertyRAI< T > implements RandomAccessibleInterval< T >
{

	final Supplier< Dimensions > dimensions;

	private final RandomAccess< T > randomAccess;

	private final int n;

	PropertyRAI( final Dimensions dimensions, final RandomAccess< T > randomAccess )
	{
		this( () -> dimensions, randomAccess );
	}

	PropertyRAI( final Supplier< Dimensions > dimensions, final RandomAccess< T > randomAccess )
	{
		this.dimensions = dimensions;
		this.randomAccess = randomAccess;
		n = dimensions.get().numDimensions();
	}

	@Override
	public T getType()
	{
		return randomAccess.getType();
	}

	@Override
	public RandomAccess< T > randomAccess()
	{
		return randomAccess;
	}

	@Override
	public RandomAccess< T > randomAccess( final Interval interval )
	{
		return randomAccess;
	}

	@Override
	public int numDimensions()
	{
		return n;
	}

	@Override
	public long min( final int d )
	{
		return 0;
	}

	@Override
	public long dimension( final int d )
	{
		return dimensions.get().dimension( d );
	}

	@Override
	public long max( final int d )
	{
		return dimension( d ) - 1;
	}

	/**
	 * For a scalar property, the values interval is 0-dimensional: a single
	 * value per element, which the default imglib2 cursor cannot iterate (it
	 * assumes at least one dimension). In that case we return a dedicated
	 * single-value cursor, whose {@code get()} is live: it reads the value of
	 * the CURRENT element through the RandomAccess, in the same way the
	 * RandomAccess obtained from this interval does.
	 */
	@Override
	public Cursor< T > cursor()
	{
		if ( n != 0 )
			return RandomAccessibleInterval.super.cursor();
		return new SingletonCursor<>( randomAccess );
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

	/**
	 * A cursor over exactly one value: the one returned by the wrapped
	 * RandomAccess. All positions are 0 (the cursor is 0-dimensional).
	 */
	private static class SingletonCursor< T > implements Cursor< T >
	{

		private final RandomAccess< T > access;

		private boolean started;

		private SingletonCursor( final RandomAccess< T > access )
		{
			this.access = access;
		}

		@Override
		public T get()
		{
			return access.get();
		}

		@Override
		public boolean hasNext()
		{
			return !started;
		}

		@Override
		public void fwd()
		{
			started = true;
		}

		@Override
		public void jumpFwd( final long steps )
		{
			if ( steps < 0 )
				throw new IllegalArgumentException( "Cannot jump a negative number of steps: " + steps );
			started = true;
		}

		@Override
		public void reset()
		{
			started = false;
		}

		@Override
		public int numDimensions()
		{
			return 0;
		}

		@Override
		public void remove()
		{
			throw new UnsupportedOperationException();
		}

		@Override
		public void localize( final double[] position )
		{
			Arrays.fill( position, 0. );
		}

		@Override
		public void localize( final float[] position )
		{
			Arrays.fill( position, 0.f );
		}

		@Override
		public void localize( final int[] position )
		{
			Arrays.fill( position, 0 );
		}

		@Override
		public void localize( final long[] position )
		{
			Arrays.fill( position, 0L );
		}

		@Override
		public void localize( final Positionable position )
		{
			for ( int d = 0; d < position.numDimensions(); d++ )
				position.setPosition( 0, d );
		}

		@Override
		public double getDoublePosition( final int d )
		{
			return 0.;
		}

		@Override
		public float getFloatPosition( final int d )
		{
			return 0.f;
		}

		@Override
		public int getIntPosition( final int d )
		{
			return 0;
		}

		@Override
		public long getLongPosition( final int d )
		{
			return 0L;
		}

		@Override
		public SingletonCursor< T > copy()
		{
			return new SingletonCursor<>( access );
		}
	}
}
