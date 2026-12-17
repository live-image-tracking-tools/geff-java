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

import net.imglib2.FinalDimensions;
import net.imglib2.Point;
import net.imglib2.RandomAccess;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.img.array.ArrayImgFactory;
import net.imglib2.type.logic.BitType;

/**
 * A string property, stored on disk as a Zarr array with the {@code string}
 * data type and the {@code vlen-utf8} codec, as the GEFF specification
 * prescribes (see {@code ZarrV3Bridge.writeV3StringDataset} and {@code
 * ZarrV3Bridge.loadStringProperty}). In memory, the values are kept in a plain
 * {@code String[]} indexed by the element index.
 * <p>
 * This is the write-side and read-side representation for the
 * specification-compliant strings. The older uint8 stopgap (strings stored as
 * var-length uint8 UTF-8 bytes) remains readable through
 * {@code VarLengthAsStringProperty}.
 */
public class StringProperty implements GeffProperty< String >
{

	private final String identifier;

	private final boolean isOptional;

	private final long numElements;

	private final ElementIndex elementIndex;

	private final String[] values;

	private final RandomAccessibleInterval< BitType > missing;

	private final RandomAccess< BitType > missingAccess;

	private final PropertyRAI< String > valuesRAI;

	/**
	 * Creates a string property from decoded values. Used on the read side
	 * ({@code ZarrV3Bridge.loadStringProperty}); {@code missing} is {@code null}
	 * for a non-optional property, and a {@code numElements}-sized 1D mask
	 * otherwise, with {@code true} meaning missing, as everywhere.
	 */
	public StringProperty(
			final String identifier,
			final String[] values,
			final RandomAccessibleInterval< BitType > missing,
			final ElementIndex sharedElementIndex )
	{
		this.identifier = identifier;
		this.numElements = values.length;
		this.values = values;
		this.missing = missing;
		this.isOptional = missing != null;
		this.elementIndex = sharedElementIndex;
		this.missingAccess = missing == null ? null : missing.randomAccess();
		this.valuesRAI = new PropertyRAI<>( new FinalDimensions(), new RA() );
	}

	/**
	 * Creates an empty writable string property for the harvest of the write
	 * side. The values start as empty strings and are filled by
	 * {@link #set(GeffProperty)} (which rejects {@code null} values from
	 * non-optional accessors); the missing mask, if any, starts cleared.
	 */
	public static StringProperty writable(
			final String identifier,
			final long numElements,
			final boolean isOptional,
			final ElementIndex sharedElementIndex )
	{
		final String[] values = new String[ ( int ) numElements ];
		Arrays.fill( values, "" );
		return new StringProperty(
				identifier,
				values,
				isOptional && numElements > 0 ? new ArrayImgFactory<>( new BitType() ).create( numElements ) : null,
				sharedElementIndex );
	}

	@Override
	public String identifier()
	{
		return identifier;
	}

	@Override
	public boolean isVarlength()
	{
		return false;
	}

	@Override
	public boolean isOptional()
	{
		return isOptional;
	}

	@Override
	public long numElements()
	{
		return numElements;
	}

	@Override
	public ElementIndex elementIndex()
	{
		return elementIndex;
	}

	@Override
	public boolean isMissing()
	{
		return isOptional && missingAccess.setPositionAndGet( elementIndex.slicePos[ 0 ] ).get();
	}

	@Override
	public RandomAccessibleInterval< String > values()
	{
		return valuesRAI;
	}

	@Override
	public void set( final GeffProperty< String > property )
	{

		if ( isOptional )
		{
			final boolean isMissing = property.isMissing();
			missingAccess.setPosition( elementIndex.slicePos[ 0 ], 0 );
			missingAccess.get().set( isMissing );
			if ( isMissing )
				return;
		}

		final String value = property.getAt();
		if ( value == null )
			throw new IllegalArgumentException( "The string property " + identifier + " received null for element "
					+ elementIndex.get() + " from a non-optional accessor: declare the accessor as optional (MaybeString) to represent missing values." );
		values[ ( int ) elementIndex.slicePos[ 0 ] ] = value;
	}

	@Override
	public String toString()
	{
		return GeffProperty.toString( this );
	}

	/**
	 * The missing mask RAI, for the write side (a plain {@code null} for
	 * non-optional properties, like {@code ImgBacked}).
	 */
	public RandomAccessibleInterval< BitType > getMissingRAI()
	{
		return missing;
	}

	/**
	 * Returns a copy of this property without the missing mask: a
	 * non-optional string property with the same values. Used by the writer
	 * when the harvest shows that no value is missing, so that an
	 * all-present optional property is written exactly like a plain one.
	 * The values array is shared, not copied.
	 */
	public StringProperty withoutMissing()
	{
		return new StringProperty( identifier, values, null, elementIndex );
	}

	private class RA extends Point implements RandomAccess< String >
	{

		RA()
		{
			super( 0 );
		}

		@Override
		public String getType()
		{
			return "";
		}

		@Override
		public String get()
		{
			return values[ ( int ) elementIndex.slicePos[ 0 ] ];
		}

		@Override
		public RandomAccess< String > copy()
		{
			return new RA();
		}
	}
}
