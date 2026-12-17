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

import org.janelia.saalfeldlab.n5.Compression;
import org.janelia.saalfeldlab.n5.N5Writer;
import org.janelia.saalfeldlab.n5.RawCompression;
import org.janelia.saalfeldlab.n5.imglib2.N5Utils;
import org.janelia.saalfeldlab.n5.zarr.DType;
import org.janelia.saalfeldlab.n5.zarr.ZarrDatasetAttributes;
import org.janelia.saalfeldlab.n5.zarr.v3.ZarrV3KeyValueWriter;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.GeffProperty;
import org.litt.geff.props.ImgBacked;
import org.litt.geff.props.StringProperty;

import net.imglib2.RandomAccessibleInterval;
import net.imglib2.converter.Converters;
import net.imglib2.type.BooleanType;
import net.imglib2.type.NativeType;
import net.imglib2.type.numeric.integer.UnsignedByteType;
import net.imglib2.util.Cast;
import net.imglib2.util.Intervals;
import net.imglib2.util.Util;

/**
 * The file-level writer of GEFF property datasets: writes the {@code values},
 * {@code missing} and {@code data} Zarr datasets of one property, or of a whole
 * {@link GeffProperties} collection, using the dataset paths of
 * {@link DatasetPaths}. This is the low-level counterpart of the harvest-based
 * {@code GeffPropertyWriter}, which collects property values from objects and
 * then calls this class to lay them on disk.
 */
public final class PropertyWriter
{

	private PropertyWriter()
	{}

	/**
	 * Write a {@code ImgBacked} {@code GeffProperty} into a geff hierarchy.
	 * <p>
	 * This will write the {@code "values"} dataset, the {@code "missing"}
	 * dataset if the property is {@link GeffProperty#isOptional() optional},
	 * and the {@code "data"} dataset if the property is
	 * {@link GeffProperty#isVarlength() var-length}.
	 * <p>
	 * The {@code optionalDType} allows to specify the endianness for the
	 * "values" dataset (or the "data" dataset for var-length properties). It
	 * must correspond to the imglib2 type {@code T} of the property. If ({@code
	 * optionalDType==null}), the default DType for {@code T} is used.
	 * <p>
	 * The "values" dataset for var-length properties is always written as
	 * {@code "<u8"}. The "missing" dataset is always written as {@code "|b1"}.
	 *
	 * @param n5
	 *            the {@code N5Writer}
	 * @param property
	 *            the property to write
	 * @param valuesPath
	 *            path to the dataset containing the property data for
	 *            fixed-length properties, or the offset and shape values for
	 *            var-length properties (relative to the container root, e.g.
	 *            "nodes/props/var_length/values")
	 * @param missingPath
	 *            path to the dataset containing the properties missing
	 *            information (for optional properties, or {@code null} if
	 *            property values must be present for all elements
	 * @param dataPath
	 *            path to the dataset containing the property data for
	 *            var-length (what offset and shape point to), or {@code null}
	 *            for fixed-length properties
	 * @param optionalDType
	 *            the exact {@link DType} (corresponding to {@code T}) to write,
	 *            or {@code null}
	 * @param optionalCompression
	 *            compression to use (or {@code null} for no compression)
	 * @param chunkSize
	 *            if {@code >0}, the chunk size in the slowest-moving dimension
	 *            (last dimension in imglib2 convention, first dimension in
	 *            numpy convention)
	 * @param <T>
	 *            the imglib2 type of the property values
	 */
	public static < T > void writeProperty(
			final N5Writer n5,
			final GeffProperty< T > property,
			final String valuesPath,
			final String missingPath,
			final String dataPath,
			final DType optionalDType,
			final Compression optionalCompression,
			final int chunkSize )
	{

		if ( valuesPath == null )
			throw new NullPointerException( "valuesPath is null" );

		// Check that property.isOptional() iff missingPath != null
		if ( property.isOptional() && missingPath == null )
			throw new IllegalArgumentException( "Property to be written is optional, but no path for the \"missing\" dataset was given" );
		if ( !property.isOptional() && missingPath != null )
			throw new IllegalArgumentException( "Property to be written is not optional, but a path for the \"missing\" dataset was given" );

		// Check that property.isVarLength() iff dataPath != null
		if ( property.isVarlength() && dataPath == null )
			throw new IllegalArgumentException( "Property to be written is var-length, but no path for the \"data\" dataset was given" );
		if ( !property.isVarlength() && dataPath != null )
			throw new IllegalArgumentException( "Property to be written is not var-length, but a path for the \"data\" dataset was given" );

		/*
		 * String properties: written as a spec-compliant Zarr string dataset
		 * (the "vlen-utf8" string extension), not through the imglib2 machinery
		 * below. See StringProperty and ZarrV3Bridge.writeV3StringDataset.
		 */
		if ( property.type() instanceof String )
		{
			if ( property.isVarlength() )
				throw new IllegalArgumentException( "String properties are never var-length." );
			if ( !( property instanceof StringProperty ) )
				throw new IllegalArgumentException( "String properties must be StringProperty instances to be written, got "
						+ property.getClass().getSimpleName() + ". Renamed, converted or wrapped string properties are not supported for writing." );
			if ( !( n5 instanceof ZarrV3KeyValueWriter ) )
				throw new IllegalArgumentException( "String datasets can only be written to Zarr v3 containers." );
			ZarrV3Bridge.writeV3StringDataset( ( ZarrV3KeyValueWriter ) n5, valuesPath, ( StringProperty ) property );
			writeMissing( n5, property, missingPath, ( ( StringProperty ) property ).getMissingRAI(),
					new DType( "|b1", null ), new RawCompression(), chunkSize );
			return;
		}

		writeNativeProperty( n5, Cast.unchecked( property ), valuesPath, missingPath, dataPath, optionalDType, optionalCompression, chunkSize );
	}

	/**
	 * Write an imglib2-typed {@code GeffProperty} (everything but the string
	 * properties of {@link #writeProperty}).
	 */
	private static < T extends NativeType< T > > void writeNativeProperty(
			final N5Writer n5,
			final GeffProperty< T > property,
			final String valuesPath,
			final String missingPath,
			final String dataPath,
			final DType optionalDType,
			final Compression optionalCompression,
			final int chunkSize )
	{
		// Check that property.type() can be written through N5
		final T type = property.type();
		if ( !( type instanceof NativeType ) )
			throw new IllegalArgumentException( "Only NativeType supported for writing. (" + type.getClass().getSimpleName() + ")" );

		/*
		 * Check that the property is instanceof either FixedLengthProperty or
		 * VarLengthProperty so that we can extract the underlying
		 * RandomAccessibleIntervals
		 */
		if ( !( property instanceof ImgBacked ) )
			throw new IllegalArgumentException( "Only ImgBacked properties supported for writing." );

		final ImgBacked< T > imgBacked = Cast.unchecked( property );

		final DType uint8 = new DType( "|b1", null );
		final DType uint64 = new DType( "<u8", null );
		final DType dType = optionalDType != null
				? optionalDType
				: DTypes.defaultDType( Cast.unchecked( type ) );
		final Compression compression = optionalCompression != null
				? optionalCompression
				: new RawCompression();

		if ( property.isVarlength() )
		{
			writeDataset( n5, valuesPath, uint64, compression, chunkSize, imgBacked.getIndexRAI() );
			writeDataset( n5, dataPath, dType, compression, chunkSize, DTypes.matchDType( imgBacked.getDataRAI(), dType, type ) );
		}
		else
		{
			writeDataset( n5, valuesPath, dType, compression, chunkSize, DTypes.matchDType( imgBacked.getDataRAI(), dType, type ) );
		}

		writeMissing( n5, property, missingPath, imgBacked.getMissingRAI(), uint8, compression, chunkSize );
	}

	/**
	 * Write the "missing" mask of an optional property, or nothing for a
	 * non-optional one. Shared by the imglib2-typed write path above and by the
	 * string write path of {@link #writeProperty}.
	 */
	private static void writeMissing(
			final N5Writer n5,
			final GeffProperty< ? > property,
			final String missingPath,
			final RandomAccessibleInterval< ? extends BooleanType< ? > > missingRAI,
			final DType uint8,
			final Compression compression,
			final int chunkSize )
	{
		if ( !property.isOptional() )
			return;
		final RandomAccessibleInterval< UnsignedByteType > missing_uint8 = Converters.convert( missingRAI,
				( b, u ) -> u.set( b.get() ? 1 : 0 ),
				new UnsignedByteType() );
		if ( n5 instanceof ZarrV3KeyValueWriter )
			/*
			 * n5-zarr 2.0.1 cannot write Zarr v3 bool arrays (the
			 * ZarrV3DataType enum has no bool), but the geff spec requires the
			 * "missing" array to be boolean. Write it directly, as a
			 * single-chunk uncompressed v3 bool array.
			 */
			ZarrV3Bridge.writeV3BoolDataset( ( ZarrV3KeyValueWriter ) n5, missingPath, missing_uint8 );
		else
			writeDataset( n5, missingPath, uint8, compression, chunkSize, missing_uint8 );
	}

	/**
	 * Write a {@code ImgBacked} {@code GeffProperty} into a geff hierarchy.
	 * <p>
	 * This will write the {@code "values"} dataset, the {@code "missing"}
	 * dataset if the property is {@link GeffProperty#isOptional() optional},
	 * and the {@code "data"} dataset if the property is
	 * {@link GeffProperty#isVarlength() var-length}.
	 * <p>
	 * The {@code optionalDType} allows to specify the endianness for the
	 * "values" dataset (or the "data" dataset for var-length properties). It
	 * must correspond to the imglib2 type {@code T} of the property. If ({@code
	 * optionalDType==null}), the default DType for {@code T} is used.
	 * <p>
	 * The "values" dataset for var-length properties is always written as
	 * {@code "<u8"}. The "missing" dataset is always written as {@code "|b1"}.
	 *
	 * @param n5
	 *            the {@code N5Writer}
	 * @param property
	 *            the property to write
	 * @param paths
	 *            path to the "values", "missing", and "data" datasets (See
	 *            {@link #writeProperty(N5Writer, GeffProperty, String, String, String, DType, Compression, int)})
	 * @param optionalDType
	 *            the exact {@link DType} (corresponding to {@code T}) to write,
	 *            or {@code null}
	 * @param optionalCompression
	 *            compression to use (or {@code null} for no compression)
	 * @param chunkSize
	 *            if {@code >0}, the chunk size in the slowest-moving dimension
	 *            (last dimension in imglib2 convention, first dimension in
	 *            numpy convention)
	 * @param <T>
	 *            the imglib2 type of the property values
	 */
	public static < T extends NativeType< T > > void writeProperty(
			final N5Writer n5,
			final GeffProperty< T > property,
			final DatasetPaths paths,
			final DType optionalDType,
			final Compression optionalCompression,
			final int chunkSize )
	{
		writeProperty( n5, property, paths.valuesPath(), paths.missingPath(), paths.dataPath(), optionalDType, optionalCompression, chunkSize );
	}

	/**
	 * Write a {@code GeffProperties} into a geff hierarchy.
	 * <p>
	 * This will call
	 * {@link #writeProperty(N5Writer, GeffProperty, DatasetPaths, DType, Compression, int)
	 * writeProperty()} for every contained property using the default dataset
	 * paths and Zarr data types. If you need more control, call
	 * {@link #writeProperty(N5Writer, GeffProperty, String, String, String, DType, Compression, int)}
	 * for individual properties.
	 * <p>
	 * Note that all properties must be {@code ImgBacked}!
	 *
	 * @param n5
	 *            the {@code N5Writer}
	 * @param properties
	 *            the properties to write
	 * @param optionalCompression
	 *            compression to use (or {@code null} for no compression)
	 * @param chunkSize
	 *            if {@code >0}, the chunk size in the slowest-moving dimension
	 *            (last dimension in imglib2 convention, first dimension in
	 *            numpy convention)
	 * @param geffGroup
	 *            path to the geff hierarchy (relative to container root)
	 */
	public static void writeProperties(
			final N5Writer n5,
			final GeffProperties properties,
			final Compression optionalCompression,
			final int chunkSize,
			final String geffGroup )
	{
		final String group = IoUtils.normalizeGroupPath( geffGroup );
		/*
		 * The GEFF v1 spec requires the "props" group of a graph group to
		 * exist, even when there are no properties. The group is otherwise
		 * created implicitly as a parent when writing the first property.
		 */
		final String propsGroup = group + properties.elementType().elementGroup() + "/props";
		if ( !n5.exists( propsGroup ) )
			n5.createGroup( propsGroup );

		final ElementType elementType = properties.elementType();
		final Compression compression = optionalCompression != null
				? optionalCompression
				: new RawCompression();
		if ( properties.id() != null )
			PropertyWriter.writeProperty( n5, Cast.unchecked( properties.id() ), DatasetPaths.ofId( elementType, geffGroup ), null, compression, chunkSize );
		for ( final GeffProperty< ? > property : properties.properties().values() )
			PropertyWriter.writeProperty( n5, Cast.unchecked( property ), DatasetPaths.ofProperty( property, elementType, geffGroup ), null, compression, chunkSize );
	}

	public record DatasetPaths( String valuesPath, String missingPath, String dataPath )
	{

		/**
		 * Default paths for the given property (relative to container root):
		 * <ul>
		 * <li>{@code "[<geffGroup>/]<elementType>/props/<identifier>/values"},</li>
		 * <li>{@code "[<geffGroup>/]<elementType>/props/<identifier>/missing"}
		 * (if property is optional), and</li>
		 * <li>{@code "[<geffGroup>/]<elementType>/props/<identifier>/data"} (if
		 * property is var-length).</li>
		 * </ul>
		 *
		 * @param property
		 *            the property to write
		 * @param elementType
		 *            which type of element ({@code NODE} or {@code EDGE}) the
		 *            property refers to
		 * @param geffGroup
		 *            path to the geff hierarchy (relative to container root)
		 */
		static DatasetPaths ofProperty(
				final GeffProperty< ? > property,
				final ElementType elementType,
				final String geffGroup )
		{
			final String group = IoUtils.normalizeGroupPath( geffGroup );
			final String propsGroup = group + elementType.elementGroup() + "/props/" + property.identifier();
			return new DatasetPaths( propsGroup + "/values",
					property.isOptional() ? propsGroup + "/missing" : null,
					property.isVarlength() ? propsGroup + "/data" : null );
		}

		/**
		 * Default paths for the given property (relative to container root):
		 * <ul>
		 * <li>{@code "<elementType>/props/<identifier>/values"},</li>
		 * <li>{@code "<elementType>/props/<identifier>/missing"} (if property
		 * is optional), and</li>
		 * <li>{@code "<elementType>/props/<identifier>/data"} (if property is
		 * var-length).</li>
		 * </ul>
		 *
		 * @param property
		 *            the property to write
		 * @param elementType
		 *            which type of element ({@code NODE} or {@code EDGE}) the
		 *            property refers to
		 */
		static DatasetPaths ofProperty(
				final GeffProperty< ? > property,
				final ElementType elementType )
		{
			return ofProperty( property, elementType, null );
		}

		/**
		 * Default paths for the id property (relative to container root):
		 * <ul>
		 * <li>{@code "[<geffGroup>/]<elementType>/ids/values"},</li>
		 * <li>{@code null},</li>
		 * <li>{@code null}.</li>
		 * </ul>
		 *
		 * @param elementType
		 *            which type of element ({@code NODE} or {@code EDGE}) the
		 *            property refers to
		 * @param geffGroup
		 *            path to the geff hierarchy (relative to container root)
		 */
		static DatasetPaths ofId(
				final ElementType elementType,
				final String geffGroup )
		{
			final String group = IoUtils.normalizeGroupPath( geffGroup );
			final String idsGroup = group + elementType.elementGroup() + "/ids";
			return new DatasetPaths( idsGroup, null, null );
		}

		/**
		 * Default paths for the id property (relative to container root):
		 * <ul>
		 * <li>{@code "<elementType>/ids/values"},</li>
		 * <li>{@code null},</li>
		 * <li>{@code null}.</li>
		 * </ul>
		 *
		 * @param elementType
		 *            which type of element ({@code NODE} or {@code EDGE}) the
		 *            property refers to
		 */
		static DatasetPaths ofId( final ElementType elementType )
		{
			return ofId( elementType, null );
		}
	}

	/**
	 * Create a Zarr dataset with the given parameters and write the given data
	 * into it, as a single region.
	 *
	 * @param n5
	 *            the {@code N5Writer}
	 * @param dataset
	 *            path of the dataset relative to the container root
	 * @param dType
	 *            the Zarr data type
	 * @param compression
	 *            the compression (may be null for none)
	 * @param chunkSize
	 *            the chunk size along the slowest-moving dimension (if <= 0,
	 *            write everything into a single block)
	 * @param data
	 *            the data to write
	 * @param <T>
	 *            the imglib2 type of the data
	 */
	static < T extends NativeType< T > > void writeDataset(
			final N5Writer n5,
			final String dataset,
			final DType dType,
			final Compression compression,
			final int chunkSize,
			final RandomAccessibleInterval< T > data )
	{
		final long[] dimensions = data.dimensionsAsLongArray();
		final int[] blockSize = Util.long2int( dimensions );
		if ( chunkSize > 0 )
			blockSize[ blockSize.length - 1 ] = chunkSize;
		/*
		 * Zarr chunk sizes must be strictly positive, even for zero-length
		 * datasets (e.g. a var-length property whose values are all empty). A
		 * zero-length dimension with chunk size 1 simply yields zero chunks.
		 */
		for ( int d = 0; d < blockSize.length; d++ )
			if ( blockSize[ d ] < 1 )
				blockSize[ d ] = 1;
		final ZarrDatasetAttributes attributes = new ZarrDatasetAttributes(
				dimensions,
				blockSize,
				dType,
				compression,
				true,
				"0" );
		n5.createDataset( dataset, attributes );
		/*
		 * N5Utils.saveRegion() determines the element type of the interval by
		 * probing its first element (IterableRealInterval#firstElement()),
		 * which dereferences a RandomAccess even when the interval is empty.
		 * For a var-length property whose values are all zero-length (e.g. a
		 * string property where every element is the empty string), the backing
		 * store has no chunks and that probe crashes with an
		 * IndexOutOfBoundsException. Skip writing data for empty intervals: the
		 * dataset created above already encodes the zero size.
		 */
		if ( Intervals.numElements( dimensions ) == 0 )
			return;
		N5Utils.saveRegion( data, n5, dataset, attributes );
	}
}
