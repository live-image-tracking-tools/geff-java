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
import net.imglib2.Dimensions;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.type.BooleanType;
import net.imglib2.type.Type;
import net.imglib2.type.numeric.integer.UnsignedLongType;

public class VarLengthWriteProperty< T extends Type< T > > extends VarLengthProperty< T >
{

	private final VarLengthData< T > propertyData;

	/*
	 * Reusable cursors for set(). They are only valid for a row of exactly the
	 * dimensions they were created for, because RandomAccessibleIntervalCursor
	 * snapshots the interval bounds at construction. This is not just a
	 * concern for adapters that return the same RAI instance with changing
	 * dimensions (e.g. StringAsVarLengthPropertyAdapter): the target values()
	 * RAI itself has dynamic dimensions. Therefore set() reuses a cursor only
	 * if the dimensions of its source match those it was created for, and
	 * re-creates it otherwise. (Constant-size rows, the common case, reuse
	 * throughout; varying-size rows pay one cursor allocation per element,
	 * like before the optimization.)
	 */

	private Cursor< T > sourceCursor;

	private final long[] sourceCursorDims;

	private Cursor< T > targetCursor;

	private final long[] targetCursorDims;

	public VarLengthWriteProperty(
			final String identifier,
			final RandomAccessibleInterval< UnsignedLongType > propertyValues,
			final VarLengthData< T > propertyData,
			final RandomAccessibleInterval< ? extends BooleanType< ? > > propertyMissing, // optional
			final ElementIndex sharedElementIndex )
	{
		super( identifier, propertyValues, propertyData, propertyMissing, sharedElementIndex );
		this.propertyData = propertyData;
		final int n = numDimensions();
		sourceCursorDims = new long[ n ];
		targetCursorDims = new long[ n ];
	}

	/**
	 * Returns a copy of this property without the missing mask: for a
	 * property whose values are all present, the mask need not be written,
	 * and the property then loads back as a plain (non-optional) property.
	 * Returns {@code this} if the property has no mask to drop.
	 */
	public VarLengthWriteProperty<T> withoutMissing() {
		if (!isOptional())
			return this;
		return new VarLengthWriteProperty<>(identifier(), valuesRAI, propertyData, null, elementIndex());
	}

	@Override
	public void set( final GeffProperty< T > property )
	{
		if ( isOptional() )
		{
			final boolean missing = property.isMissing();
			missingAccess.get().set( missing );
			if ( missing )
				return;
		}

		final long offset = propertyData.size();
		valuesAccess.setPositionAndGet( 0 ).set( offset );
		/*
		 * The shape values are stored in numpy order (slowest axis first), as
		 * mandated by the geff spec: values column i+1 is the size of numpy
		 * axis i. The imglib2 dimensions of the entry RAI are the numpy ones
		 * reversed (imglib2 dimension 0 is the fastest-varying one), so the
		 * RAI dimension i goes to values column n-i.
		 */
		final Dimensions dims = property.dimensions();
		final int n = numDimensions();
		for ( int i = 0; i < n; i++ )
			valuesAccess.setPositionAndGet( n - i ).set( dims.dimension( i ) );

		updateDataOffset( true );

		final RandomAccessibleInterval< T > source = property.values();
		final int size = ( int ) source.size();
		propertyData.growBy( size );
		targetCursor = cursorFor( values(), targetCursor, targetCursorDims );
		sourceCursor = cursorFor( source, sourceCursor, sourceCursorDims );
		while ( sourceCursor.hasNext() )
			targetCursor.next().set( sourceCursor.next() );
	}

	/**
	 * Returns a cursor over {@code rai}, reusing {@code cursor} if it was
	 * created for exactly the same dimensions (the current ones are compared
	 * with and stored in {@code dims}), and creating a new one otherwise.
	 */
	private Cursor< T > cursorFor(
			final RandomAccessibleInterval< T > rai,
			final Cursor< T > cursor,
			final long[] dims )
	{
		boolean matches = ( cursor != null );
		for ( int i = 0; matches && i < dims.length; i++ )
			matches = ( rai.dimension( i ) == dims[ i ] );
		if ( matches )
		{
			cursor.reset();
			return cursor;
		}
		for ( int i = 0; i < dims.length; i++ )
			dims[ i ] = rai.dimension( i );
		return rai.cursor();
	}
}
