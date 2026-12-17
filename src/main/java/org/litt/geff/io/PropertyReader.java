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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.janelia.saalfeldlab.n5.DatasetAttributes;
import org.janelia.saalfeldlab.n5.N5Reader;
import org.janelia.saalfeldlab.n5.imglib2.N5Utils;
import org.janelia.saalfeldlab.n5.zarr.DType;
import org.litt.geff.GeffException;
import org.litt.geff.PropMetadata;
import org.litt.geff.props.ElementIndex;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.FixedLengthProperty;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.GeffProperty;
import org.litt.geff.props.GeffPropertySpec;
import org.litt.geff.props.GeffPropertySpecs;
import org.litt.geff.props.VarLengthProperty;

import com.google.gson.reflect.TypeToken;

import net.imglib2.Dimensions;
import net.imglib2.FinalDimensions;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.cache.img.CachedCellImg;
import net.imglib2.converter.Converters;
import net.imglib2.type.NativeType;
import net.imglib2.type.logic.BoolType;
import net.imglib2.type.numeric.IntegerType;
import net.imglib2.type.numeric.integer.UnsignedByteType;
import net.imglib2.type.numeric.integer.UnsignedLongType;

/**
 * The file-level reader of GEFF property datasets: reads the specs of the
 * properties declared in the metadata, then the {@code values}, {@code
 * missing} and {@code data} Zarr datasets of each property, as one
 * {@link GeffProperties} collection sharing a single {@link ElementIndex}. This
 * is the read counterpart of {@link PropertyWriter}.
 */
public final class PropertyReader
{

	private PropertyReader()
	{}

	/**
	 * Read all {@link GeffPropertySpecs} for edges or nodes of a geff hierarchy
	 * at the root of {@code n5}.
	 *
	 * @param n5
	 *            the {@code N5Reader}
	 * @param elementType
	 *            for which type of element ({@code NODE} or {@code EDGE}) to
	 *            read the specs
	 * @return the {@code GeffPropertySpecs} for the given {@code ElementType}
	 * @throws GeffException
	 *             if a group is defined in the metadata but missing from the
	 *             data.
	 */
	public static GeffPropertySpecs loadPropertySpecs( final N5Reader n5, final ElementType elementType ) throws GeffException
	{
		return loadPropertySpecs( n5, elementType, null );
	}

	/**
	 * Read all {@link GeffPropertySpecs} for edges or nodes of a geff
	 * hierarchy.
	 *
	 * @param n5
	 *            the {@code N5Reader}
	 * @param elementType
	 *            for which type of element ({@code NODE} or {@code EDGE}) to
	 *            read the specs
	 * @param geffGroup
	 *            path to the geff hierarchy (relative to container root)
	 * @return the {@code GeffPropertySpecs} for the given {@code ElementType}
	 * @throws GeffException
	 *             if a group is defined in the metadata but missing from the
	 *             data.
	 */
	public static GeffPropertySpecs loadPropertySpecs(
			final N5Reader n5,
			final ElementType elementType,
			final String geffGroup ) throws GeffException
	{

		final String group = IoUtils.normalizeGroupPath( geffGroup );
		final String idValuesDataset = group + elementType.elementGroup() + "/ids";
		final DatasetAttributes attrIds = DTypes.attrs( n5, idValuesDataset );
		final DType idDType = DTypes.dType( attrIds );
		final GeffPropertySpec id = new GeffPropertySpec( "id", elementType, false, false, idDType, new FinalDimensions() );
		if ( !( N5Utils.type( id.dType().getDataType() ) instanceof IntegerType ) )
			throw new IllegalArgumentException( idValuesDataset + " must be an integer type" );

		final List< GeffPropertySpec > properties = new ArrayList<>();
		final Map< String, Object > propsMetadata = n5.getAttribute( group,
				elementType.propMetadataAttribute(),
				new TypeToken< Map< String, Object > >()
				{}.getType() );

		if ( propsMetadata != null )
			for ( final Map.Entry< String, Object > entry : propsMetadata.entrySet() )
			{
				@SuppressWarnings( "unchecked" )
				final Map< String, Object > propMap = entry.getValue() instanceof Map
						? ( Map< String, Object > ) entry.getValue()
						: null;
				final PropMetadata metadata = PropMetadata.fromMap( propMap, entry.getKey() );
				final GeffPropertySpec spec = loadPropertySpec( n5, group, elementType, metadata );
				properties.add( spec );
			}
		return new GeffPropertySpecs( elementType, id, properties );
	}

	/**
	 * Read the {@code GeffPropertySpec} for the property with the given
	 * {@code metadata}.
	 *
	 * @param n5
	 *            the {@code N5Reader}
	 * @param group
	 *            path to the geff hierarchy (relative to container root,
	 *            already {@link IoUtils#normalizeGroupPath normalized})
	 * @param elementType
	 *            which type of element ({@code NODE} or {@code EDGE}) the
	 *            property refers to
	 * @param metadata
	 *            the property metadata (identifier, etc.)
	 * @return the {@code GeffPropertySpec} for the given property
	 * @throws GeffException
	 *             if a group is defined in the metadata but missing from the
	 *             data.
	 */
	private static GeffPropertySpec loadPropertySpec(
			final N5Reader n5,
			final String group, // must be either "" or have a trailing slash
			final ElementType elementType,
			final PropMetadata metadata ) throws GeffException
	{

		final String propsGroup = group + elementType.elementGroup() + "/props/" + metadata.getIdentifier();

		/*
		 * String properties: their values dataset carries the Zarr v3 "string"
		 * data type, which n5-zarr does not register, so the attributes lookup
		 * below would fail. We mark the spec with a null DType instead (and
		 * load it with ZarrV3Bridge.loadStringProperty). The missing-ness
		 * detection below works as usual.
		 */
		if ( "str".equals( metadata.getDtype() ) )
		{
			final DatasetAttributes attrMissing = DTypes.attrs( n5, propsGroup + "/missing" );
			return new GeffPropertySpec( metadata.getIdentifier(), elementType, false, attrMissing != null, null, new FinalDimensions() );
		}

		// The spec default for the optional varlength flag is false.
		final boolean isVarLength = Boolean.TRUE.equals( metadata.getVarlength() );

		final DatasetAttributes attrValues = DTypes.attrs( n5, propsGroup + "/values" );
		if ( attrValues == null )
			throw new GeffException( "The metadata defines a property " + propsGroup + " but the corresponding \"values\" dataset is missing." );

		final DatasetAttributes attrMissing = DTypes.attrs( n5, propsGroup + "/missing" );
		final DatasetAttributes attrData = isVarLength ? DTypes.attrs( n5, propsGroup + "/data" ) : null;

		final DType dType = isVarLength ? DTypes.dType( attrData ) : DTypes.dType( attrValues );
		final boolean isOptional = attrMissing != null;

		final Dimensions dimensions;
		if ( isVarLength )
		{
			final long[] valuesDim = attrValues.getDimensions();
			final int numDimensions = ( int ) ( valuesDim[ 0 ] - 1 );
			dimensions = FinalDimensions.wrap( new long[ numDimensions ] );
		}
		else
		{
			final long[] valuesDim = attrValues.getDimensions();
			final long[] propertyDim = Arrays.copyOf( valuesDim, valuesDim.length - 1 );
			dimensions = FinalDimensions.wrap( propertyDim );
		}

		return new GeffPropertySpec( metadata.getIdentifier(), elementType, isVarLength, isOptional, dType, dimensions );
	}

	/**
	 * Read all {@link GeffProperties} for edges or nodes of a geff hierarchy at
	 * the root of {@code n5}.
	 *
	 * @param n5
	 *            the {@code N5Reader}
	 * @param elementType
	 *            for which type of element ({@code NODE} or {@code EDGE}) to
	 *            read the properties
	 * @return the {@code GeffProperties} for the given {@code ElementType}
	 * @throws GeffException
	 *             if a group is defined in the metadata but missing from the
	 *             data.
	 */
	public static GeffProperties loadProperties( final N5Reader n5, final ElementType elementType ) throws GeffException
	{
		return loadProperties( n5, elementType, null );
	}

	/**
	 * Read all {@link GeffProperties} for edges or nodes of a geff hierarchy.
	 *
	 * @param n5
	 *            the {@code N5Reader}
	 * @param elementType
	 *            for which type of element ({@code NODE} or {@code EDGE}) to
	 *            read the properties
	 * @param geffGroup
	 *            path to the geff hierarchy (relative to container root)
	 * @return the {@code GeffProperties} for the given {@code ElementType}
	 * @throws GeffException
	 *             if a group is defined in the metadata but missing from the
	 *             data.
	 *
	 */
	public static GeffProperties loadProperties(
			final N5Reader n5,
			final ElementType elementType,
			final String geffGroup ) throws GeffException
	{
		return loadProperties( n5, loadPropertySpecs( n5, elementType, geffGroup ), geffGroup );
	}

	/**
	 * Read all {@link GeffProperties} for edges or nodes of a geff hierarchy at
	 * the root of {@code n5}.
	 *
	 * @param n5
	 *            the {@code N5Reader}
	 * @param specs
	 *            specs for all properties to read
	 * @return the {@code GeffProperties} for the given specs
	 */
	public static GeffProperties loadProperties( final N5Reader n5, final GeffPropertySpecs specs ) throws GeffException
	{
		return loadProperties( n5, specs, null );
	}

	/**
	 * Read all {@link GeffProperties} for edges or nodes of a geff hierarchy.
	 *
	 * @param n5
	 *            the {@code N5Reader}
	 * @param specs
	 *            specs for all properties to read
	 * @param geffGroup
	 *            path to the geff hierarchy (relative to container root)
	 * @return the {@code GeffProperties} for the given specs
	 */
	public static GeffProperties loadProperties(
			final N5Reader n5,
			final GeffPropertySpecs specs,
			final String geffGroup ) throws GeffException
	{

		final String group = IoUtils.normalizeGroupPath( geffGroup );
		final ElementType elementType = specs.elementType();
		final String idValuesDataset = group + elementType.elementGroup() + "/ids";
		final ElementIndex index = new ElementIndex();
		final GeffProperty< ? extends IntegerType< ? > > id = loadFixedLengthProperty( n5, "id", index, idValuesDataset, null );

		final List< GeffProperty< ? > > properties = new ArrayList<>();
		for ( final Map.Entry< String, GeffPropertySpec > entry : specs.properties().entrySet() )
		{
			final String identifier = entry.getKey();
			final GeffPropertySpec spec = entry.getValue();
			final String propsGroup = group + elementType.elementGroup() + "/props/" + identifier;
			final GeffProperty< ? > property;
			if ( spec.dType() == null )
			{
				// A string property (see loadPropertySpec): loaded by hand,
				// n5-zarr does not know the "string" data type.
				property = ZarrV3Bridge.loadStringProperty( n5, identifier, index,
						propsGroup + "/values",
						spec.isOptional() ? propsGroup + "/missing" : null );
			}
			else if ( spec.isVarLength() )
			{
				property = loadVarLengthProperty( n5, identifier, index,
						propsGroup + "/values",
						spec.isOptional() ? propsGroup + "/missing" : null,
						propsGroup + "/data" );
			}
			else
			{
				property = loadFixedLengthProperty( n5, identifier, index,
						propsGroup + "/values",
						spec.isOptional() ? propsGroup + "/missing" : null );
			}
			properties.add( property );
		}

		return new GeffProperties( elementType, id, properties );
	}

	/**
	 * Create a fixed-length {@code GeffProperty} tied to the datasets at {@code
	 * valuesPath} and (optionally) {@code missingPath}.
	 * <p>
	 * The last dimension of the values dataset is the element (node/edge)
	 * index, the remaining dimensions are property dimensions. That is, a
	 * scalar property has a 1D values dataset, a vector property has a 2D
	 * values dataset, and so on.
	 *
	 * @param n5
	 *            the {@code N5Reader}
	 * @param identifier
	 *            the identifier of the property (e.g. "x")
	 * @param sharedElementIndex
	 *            the shared {@code ElementIndex} of the property, specifying
	 *            for which element the property values are currently exposed.
	 * @param valuesPath
	 *            path to the dataset containing the property values (relative
	 *            to the container root, e.g. "nodes/props/x/values")
	 * @param missingPath
	 *            path to the dataset containing the properties missing
	 *            information (for optional properties, or {@code null} if
	 *            property values must be present for all elements
	 * @return a {@code GeffProperty}
	 * @param <T>
	 *            the imglib2 type of the property values
	 */
	public static < T extends NativeType< T > > GeffProperty< T > loadFixedLengthProperty(
			final N5Reader n5,
			final String identifier,
			final ElementIndex sharedElementIndex,
			final String valuesPath,
			final String missingPath )
	{

		final RandomAccessibleInterval< T > values = N5Utils.open( n5, valuesPath );
		final RandomAccessibleInterval< BoolType > missing;
		if ( missingPath != null )
		{
			final CachedCellImg< UnsignedByteType, ? > missing_uint8 = N5Utils.open( n5, missingPath );
			missing = Converters.convert( missing_uint8, ( u, b ) -> b.set( u.get() != 0 ), new BoolType() );
		}
		else
		{
			missing = null;
		}
		return new FixedLengthProperty<>( identifier, values, missing, sharedElementIndex );
	}

	/**
	 * Create a var-length {@code GeffProperty} tied to the datasets at {@code
	 * valuesPath}, (optionally) {@code missingPath}, and {@code dataPath}.
	 * <p>
	 * The last dimension of the values dataset is the element (node/edge)
	 * index, the first dimensions specifies the offset and shape of the
	 * property for any given element (the length the first dimension {@code -1}
	 * is the number property dimensions}.
	 *
	 * @param n5
	 *            the {@code N5Reader}
	 * @param identifier
	 *            the identifier of the property (e.g. "var_length")
	 * @param sharedElementIndex
	 *            the shared {@code ElementIndex} of the property, specifying
	 *            for which element the property values are currently exposed.
	 * @param valuesPath
	 *            path to the dataset containing the property offset and shape
	 *            values (relative to the container root, e.g.
	 *            "nodes/props/var_length/values")
	 * @param missingPath
	 *            path to the dataset containing the properties missing
	 *            information (for optional properties, or {@code null} if
	 *            property values must be present for all elements
	 * @param dataPath
	 *            path to the dataset containing the property data (what offset
	 *            and shape point to)
	 * @return a {@code GeffProperty}
	 * @param <T>
	 *            the imglib2 type of the property values
	 */
	public static < T extends NativeType< T > > GeffProperty< T > loadVarLengthProperty(
			final N5Reader n5,
			final String identifier,
			final ElementIndex sharedElementIndex,
			final String valuesPath,
			final String missingPath,
			final String dataPath )
	{

		final RandomAccessibleInterval< UnsignedLongType > values = N5Utils.open( n5, valuesPath );
		final RandomAccessibleInterval< BoolType > missing;
		if ( missingPath != null )
		{
			final CachedCellImg< UnsignedByteType, ? > missing_uint8 = N5Utils.open( n5, missingPath );
			missing = Converters.convert( missing_uint8, ( u, b ) -> b.set( u.get() != 0 ), new BoolType() );
		}
		else
		{
			missing = null;
		}
		final RandomAccessibleInterval< T > data = N5Utils.open( n5, dataPath );
		return new VarLengthProperty<>( identifier, values, data, missing, sharedElementIndex );
	}

	/**
	 * Create a {@code GeffProperty} tied to the datasets at {@code valuesPath},
	 * and (optionally) {@code missingPath}and {@code dataPath}.
	 * <p>
	 * If {@code missingPath != null} the property is
	 * {@link GeffProperty#isOptional() optional} (otherwise must be present for
	 * every element).
	 * <p>
	 * If {@code dataPath != null} the property is
	 * {@link GeffProperty#isVarlength() var-length} (otherwise fixed-length).
	 * <p>
	 * For fixed-length properties: The last dimension of the values dataset is
	 * the element (node/edge) index, the remaining dimensions are property
	 * dimensions. That is, a scalar property has a 1D values dataset, a vector
	 * property has a 2D values dataset, and so on.
	 * <p>
	 * For var-length propeties: The last dimension of the values dataset is the
	 * element (node/edge) index, the first dimensions specifies the offset and
	 * shape of the property for any given element (the length the first
	 * dimension {@code -1} is the number property dimensions}.
	 *
	 * @param n5
	 *            the {@code N5Reader}
	 * @param identifier
	 *            the identifier of the property (e.g. "var_length")
	 * @param sharedElementIndex
	 *            the shared {@code ElementIndex} of the property, specifying
	 *            for which element the property values are currently exposed.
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
	 * @param <T>
	 *            the imglib2 type of the property values
	 * @return a {@code GeffProperty}
	 */
	public static < T extends NativeType< T > > GeffProperty< T > loadProperty(
			final N5Reader n5,
			final String identifier,
			final ElementIndex sharedElementIndex,
			final String valuesPath,
			final String missingPath,
			final String dataPath )
	{

		final RandomAccessibleInterval< BoolType > missing;
		if ( missingPath != null )
		{
			final CachedCellImg< UnsignedByteType, ? > missing_uint8 = N5Utils.open( n5, missingPath );
			missing = Converters.convert( missing_uint8, ( u, b ) -> b.set( u.get() != 0 ), new BoolType() );
		}
		else
		{
			missing = null;
		}

		if ( dataPath == null )
		{
			// fixed-length
			final RandomAccessibleInterval< T > values = N5Utils.open( n5, valuesPath );
			return new FixedLengthProperty<>( identifier, values, missing, sharedElementIndex );
		}
		else
		{
			// var-length
			final RandomAccessibleInterval< UnsignedLongType > values = N5Utils.open( n5, valuesPath );
			final RandomAccessibleInterval< T > data = N5Utils.open( n5, dataPath );
			return new VarLengthProperty<>( identifier, values, data, missing, sharedElementIndex );
		}
	}
}
