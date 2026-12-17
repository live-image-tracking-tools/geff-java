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

import java.util.EnumMap;

import org.janelia.saalfeldlab.n5.DataType;
import org.janelia.saalfeldlab.n5.DatasetAttributes;
import org.janelia.saalfeldlab.n5.N5Reader;
import org.janelia.saalfeldlab.n5.imglib2.N5Utils;
import org.janelia.saalfeldlab.n5.zarr.DType;
import org.janelia.saalfeldlab.n5.zarr.ZarrDatasetAttributes;
import org.janelia.saalfeldlab.n5.zarr.v3.ZarrV3DataType;
import org.janelia.saalfeldlab.n5.zarr.v3.ZarrV3DatasetAttributes;

import net.imglib2.RandomAccessibleInterval;
import net.imglib2.converter.Converters;
import net.imglib2.type.NativeType;
import net.imglib2.type.numeric.IntegerType;
import net.imglib2.type.numeric.integer.ByteType;
import net.imglib2.type.numeric.integer.IntType;
import net.imglib2.type.numeric.integer.LongType;
import net.imglib2.type.numeric.integer.ShortType;
import net.imglib2.type.numeric.integer.UnsignedByteType;
import net.imglib2.type.numeric.integer.UnsignedIntType;
import net.imglib2.type.numeric.integer.UnsignedLongType;
import net.imglib2.type.numeric.integer.UnsignedShortType;
import net.imglib2.util.Intervals;

/**
 * Conversion utilities between the imglib2 {@link NativeType} instances of the
 * in-memory properties, the N5/Zarr {@link DType} type strings, and the NumPy
 * names the GEFF specification uses in the property manifest. Shared by the
 * property reader ({@link PropertyReader}), the property writer
 * ({@link PropertyWriter}) and {@code GeffPropertyWriter}.
 */
public final class DTypes
{

	private DTypes()
	{}

	/**
	 * Get the {@link DType} of a Zarr dataset, for both Zarr v2 (the {@code
	 * DType} carries the type string directly) and Zarr v3 (a
	 * {@link ZarrV3DataType} that is mapped back to a little-endian type
	 * string).
	 */
	static DType dType( final DatasetAttributes attributes )
	{
		if ( attributes instanceof ZarrV3DatasetAttributes )
			return new DType( typestrs.get( ( ( ZarrV3DatasetAttributes ) attributes ).getDType().getDataType() ), null );
		return ( ( ZarrDatasetAttributes ) attributes ).getDType();
	}

	static DatasetAttributes attrs( final N5Reader n5, final String dataset )
	{
		return n5.getDatasetAttributes( dataset );
	}

	/**
	 * The {@link DType} to use when writing a property of the given imglib2
	 * type, when the user did not specify one.
	 */
	public static < T extends NativeType< T > > DType defaultDType( final T type )
	{
		return new DType( typestrs.get( N5Utils.dataType( type ) ), null );
	}

	/**
	 * The GEFF specification name of the given {@link DType}'s data type, as
	 * written to the {@code dtype} field of a
	 * {@link org.litt.geff.PropMetadata} manifest entry, e.g. {@code "float64"}
	 * for {@code "<f8"}. These are the NumPy names used by the GEFF
	 * specification and by the geff-python implementation.
	 *
	 * @param dType
	 *            the {@link DType}
	 * @return the specification name of its data type.
	 */
	public static String specDTypeName( final DType dType )
	{
		return switch ( dType.getDataType() )
		{
		case INT8 -> "int8";
		case UINT8 -> "uint8";
		case INT16 -> "int16";
		case UINT16 -> "uint16";
		case INT32 -> "int32";
		case UINT32 -> "uint32";
		case INT64 -> "int64";
		case UINT64 -> "uint64";
		case FLOAT32 -> "float32";
		case FLOAT64 -> "float64";
		case STRING -> "str";
		case OBJECT -> throw new IllegalArgumentException( "No GEFF specification name for the data type OBJECT." );
		};
	}

	/**
	 * If the requested {@link DType} has a data type different from the imglib2
	 * type of the interval (e.g. writing a {@code long}-backed property as
	 * {@code "<i8"}, as the GEFF mesh specification mandates for the
	 * "mesh_triangles" data), returns a view of the interval converted to the
	 * matching imglib2 type. Values are converted one by one through the
	 * imglib2 {@link IntegerType} accessors, so writing a signed DType for
	 * values outside the signed range wraps around. Returns the input interval
	 * unchanged when the data types match, or when the interval is empty (there
	 * is nothing to convert, and probing the type of an empty interval is not
	 * possible).
	 */
	@SuppressWarnings( { "unchecked", "rawtypes" } )
	static < T extends NativeType< T > > RandomAccessibleInterval< T > matchDType(
			final RandomAccessibleInterval< T > img,
			final DType dType,
			final T type )
	{
		if ( Intervals.numElements( img ) == 0 || dType.getDataType() == N5Utils.dataType( type ) )
			return img;

		// Only integer imglib2 types can be converted to an integer DType at
		// write time. Fail eagerly with a clear message rather than letting a
		// ClassCastException surface from within the converter later.
		if ( !( type instanceof IntegerType ) )
			throw new IllegalArgumentException(
					"Cannot write a property with imglib2 type " + type.getClass().getSimpleName()
							+ " as DType " + dType + ". Only integer imglib2 types can be written as a different (integer) DType." );

		final NativeType< ? > target = switch ( dType.getDataType() )
		{
		case INT8 -> new ByteType();
		case UINT8 -> new UnsignedByteType();
		case INT16 -> new ShortType();
		case UINT16 -> new UnsignedShortType();
		case INT32 -> new IntType();
		case UINT32 -> new UnsignedIntType();
		case INT64 -> new LongType();
		case UINT64 -> new UnsignedLongType();
		default -> throw new IllegalArgumentException(
				"Cannot write a property with imglib2 type " + type.getClass().getSimpleName()
						+ " as DType " + dType + "." );
		};
		return ( RandomAccessibleInterval< T > ) Converters.convert(
				img,
				( s, t ) -> ( ( IntegerType ) t ).setInteger( ( ( IntegerType ) s ).getIntegerLong() ),
				( T ) target );
	}

	// copied from DType, modified to use little-endian
	private static final EnumMap< DataType, String > typestrs = new EnumMap<>( DataType.class );

	static
	{
		typestrs.put( DataType.INT8, "|i1" );
		typestrs.put( DataType.UINT8, "|u1" );
		typestrs.put( DataType.INT16, "<i2" );
		typestrs.put( DataType.UINT16, "<u2" );
		typestrs.put( DataType.INT32, "<i4" );
		typestrs.put( DataType.UINT32, "<u4" );
		typestrs.put( DataType.INT64, "<i8" );
		typestrs.put( DataType.UINT64, "<u8" );
		typestrs.put( DataType.FLOAT32, "<f4" );
		typestrs.put( DataType.FLOAT64, "<f8" );
		typestrs.put( DataType.STRING, "|O" );
		typestrs.put( DataType.OBJECT, "|O" );
	}
}
