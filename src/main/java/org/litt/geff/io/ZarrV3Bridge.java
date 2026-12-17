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

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import org.janelia.saalfeldlab.n5.GsonKeyValueN5Reader;
import org.janelia.saalfeldlab.n5.KeyValueAccess;
import org.janelia.saalfeldlab.n5.N5Reader;
import org.janelia.saalfeldlab.n5.N5URI;
import org.janelia.saalfeldlab.n5.imglib2.N5Utils;
import org.janelia.saalfeldlab.n5.readdata.ReadData;
import org.janelia.saalfeldlab.n5.zarr.v3.ZarrV3KeyValueWriter;
import org.litt.geff.GeffException;
import org.litt.geff.props.ElementIndex;
import org.litt.geff.props.GeffProperty;
import org.litt.geff.props.StringProperty;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import net.imglib2.Cursor;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.cache.img.CachedCellImg;
import net.imglib2.img.array.ArrayImgFactory;
import net.imglib2.type.logic.BitType;
import net.imglib2.type.numeric.integer.UnsignedByteType;

/**
 * The hand-written Zarr v3 dataset bridge: the read and write implementations
 * for the two GEFF data types n5-zarr does not support, the {@code bool} of
 * the optional properties missing masks, and the {@code string} of string
 * properties. See the README section "Boolean and string datasets: a
 * hand-written bridge in the N5 layer" for the rationale, the layout, and its
 * limitations (plain codec chain only, single-chunk uncompressed datasets,
 * and the decision not to read geff-python-written sharded strings for now).
 * <p>
 * This class is meant to be deleted once n5-zarr registers both data types,
 * at which point {@code PropertyReader} and {@code PropertyWriter} go back to
 * plain n5 calls for both.
 */
public final class ZarrV3Bridge
{

	private ZarrV3Bridge()
	{}

	/**
	 * Create a string {@code GeffProperty} from the Zarr v3 string dataset at
	 * {@code valuesPath}, and optionally the "missing" mask at {@code
	 * missingPath}.
	 * <p>
	 * n5-zarr does not know the Zarr v3 {@code string} data type, so the
	 * dataset is read by hand: the {@code zarr.json} of the array is parsed,
	 * and the chunks of the {@code vlen-utf8} codec are decoded. Only the
	 * layout written by {@link #writeV3StringDataset} is supported: the
	 * codec chain must be exactly [{@code vlen-utf8}], with regular chunking
	 * and no compression. Datasets written by other implementations (e.g.
	 * geff-python adds zstd compression and sharding) fail with an
	 * explanatory error.
	 *
	 * @param n5
	 *            the {@code N5Reader}
	 * @param identifier
	 *            the identifier of the property (e.g. "label")
	 * @param sharedElementIndex
	 *            the shared {@code ElementIndex} of the property
	 * @param valuesPath
	 *            path to the string dataset (relative to the container root,
	 *            e.g. "nodes/props/label/values")
	 * @param missingPath
	 *            path to the dataset containing the properties missing
	 *            information, or {@code null} if property values must be
	 *            present for all elements
	 * @return a string {@code GeffProperty}
	 * @throws GeffException
	 *             if the dataset cannot be read.
	 */
	public static GeffProperty< String > loadStringProperty(
			final N5Reader n5,
			final String identifier,
			final ElementIndex sharedElementIndex,
			final String valuesPath,
			final String missingPath ) throws GeffException
	{
		if ( !( n5 instanceof GsonKeyValueN5Reader ) )
			throw new GeffException( "String datasets can only be read from a key-value based Zarr reader." );
		final KeyValueAccess access = ( ( GsonKeyValueN5Reader ) n5 ).getKeyValueAccess();
		final String normalized = N5URI.normalizeGroupPath( valuesPath );

		/*
		 * The zarr.json of the values dataset. n5-zarr cannot see the
		 * dataset, so any error is ours to report with a clear message.
		 */
		final JsonObject json;
		try
		{
			final byte[] bytes = access.createReadData( access.compose( n5.getURI(), normalized, "zarr.json" ) ).allBytes();
			json = JsonParser.parseString( new String( bytes, StandardCharsets.UTF_8 ) ).getAsJsonObject();
		}
		catch ( final Exception e )
		{
			throw new GeffException( "Cannot read the string dataset " + valuesPath + ": " + e.getMessage() );
		}

		final JsonElement dataType = json.get( "data_type" );
		if ( dataType == null || !"string".equals( dataType.getAsString() ) )
			throw new GeffException( "The dataset " + valuesPath + " is not a string dataset (data_type is "
					+ ( dataType == null ? "absent" : dataType.getAsString() ) + ")." );

		final JsonArray codecs = json.getAsJsonArray( "codecs" );
		if ( codecs == null || codecs.size() != 1 || !"vlen-utf8".equals( codecs.get( 0 ).getAsJsonObject().get( "name" ).getAsString() ) )
			throw new GeffException( "The string dataset " + valuesPath + " uses the codecs " + codecs
					+ ", but only the plain [\"vlen-utf8\"] chain (no compression, no sharding) is supported. "
					+ "Datasets written by other implementations (e.g. geff-python, which compresses with zstd and shards) "
					+ "cannot be read yet." );

		final long n;
		final long chunkSize;
		try
		{
			n = json.getAsJsonArray( "shape" ).get( 0 ).getAsLong();
			chunkSize = json.getAsJsonObject( "chunk_grid" ).getAsJsonObject( "configuration" )
					.getAsJsonArray( "chunk_shape" ).get( 0 ).getAsLong();
		}
		catch ( final Exception e )
		{
			throw new GeffException( "The string dataset " + valuesPath + " has a malformed zarr.json: cannot read its shape and chunk shape (" + e.getMessage() + ")." );
		}
		if ( n < 0 || chunkSize <= 0 )
			throw new GeffException( "The string dataset " + valuesPath + " has a malformed zarr.json: shape " + n
					+ " must be non-negative and the chunk shape " + chunkSize + " must be positive." );

		// Decode the chunks: "c/0", "c/1", ... Each chunk holds up to
		// chunkSize elements; the last one may hold fewer.
		final String[] values = new String[ ( int ) n ];
		final long numChunks = n == 0 ? 0 : ( n + chunkSize - 1 ) / chunkSize;
		for ( long c = 0; c < numChunks; c++ )
		{
			final byte[] chunk;
			try
			{
				chunk = access.createReadData( access.compose( n5.getURI(), normalized, "c", Long.toString( c ) ) ).allBytes();
			}
			catch ( final Exception e )
			{
				throw new GeffException( "Cannot read the chunk " + c + " of the string dataset " + valuesPath + ": " + e.getMessage() );
			}
			try
			{
				decodeVlenUtf8( chunk, c * chunkSize, values );
			}
			catch ( final RuntimeException e )
			{
				throw new GeffException( "The chunk " + c + " of the string dataset " + valuesPath + " is corrupt or does not follow the vlen-utf8 layout: " + e.getMessage() );
			}
		}

		// The missing mask, read as everywhere else (a v3 bool array,
		// registered through the adapter installed by openZarrReader).
		final RandomAccessibleInterval< BitType > missing;
		if ( missingPath != null )
		{
			final CachedCellImg< UnsignedByteType, ? > missing_uint8 = N5Utils.open( n5, missingPath );
			missing = new ArrayImgFactory<>( new BitType() ).create( n );
			for ( long i = 0; i < n; i++ )
				missing.randomAccess().setPositionAndGet( i ).set( missing_uint8.randomAccess().setPositionAndGet( i ).get() != 0 );
		}
		else
		{
			missing = null;
		}

		return new StringProperty( identifier, values, missing, sharedElementIndex );
	}

	/**
	 * Decodes one chunk of a {@code vlen-utf8} dataset: a little-endian
	 * uint32 element count, then per element a uint32 byte length followed by
	 * its UTF-8 bytes. The decoded strings are written into {@code values}
	 * starting at index {@code first}.
	 */
	private static void decodeVlenUtf8( final byte[] chunk, final long first, final String[] values )
	{
		final ByteBuffer buffer = ByteBuffer.wrap( chunk ).order( ByteOrder.LITTLE_ENDIAN );
		final int count = buffer.getInt();
		if ( count < 0 || first + count > values.length )
			throw new IllegalArgumentException( "the element count " + count + " is out of range for the values array of length "
					+ values.length + " at first index " + first );
		for ( int i = 0; i < count; i++ )
		{
			final int len = buffer.getInt();
			final byte[] bytes = new byte[ len ];
			buffer.get( bytes );
			values[ ( int ) first + i ] = new String( bytes, StandardCharsets.UTF_8 );
		}
	}

	/**
	 * Writes the parent groups and the {@code zarr.json} of a hand-written
	 * Zarr v3 dataset: a 1-D array of the given length, data type, fill value
	 * and codecs, with a single regular chunk (chunk sizes must be strictly
	 * positive) and the default {@code /} chunk-key encoding. Callers then
	 * write their chunk as {@code c/0}.
	 * <p>
	 * This is the shared template of the dataset types n5-zarr cannot write
	 * itself and geff-java writes by hand (currently {@code bool} for the
	 * missing masks, and {@code string} for string properties); the template
	 * keeps their {@code zarr.json} from drifting apart.
	 */
	private static String writeV3ManualDatasetZarrJson(
			final ZarrV3KeyValueWriter n5,
			final String dataset,
			final long n,
			final String dataType,
			final JsonElement fillValue,
			final JsonArray codecs )
	{
		final KeyValueAccess access = n5.getKeyValueAccess();
		final String normalized = N5URI.normalizeGroupPath( dataset );

		// Parent groups. writeProperty writes "values" (and "data") before
		// "missing", so the parent groups normally exist already; create them
		// defensively anyway. createGroup() creates all ancestors.
		final int lastSlash = normalized.lastIndexOf( '/' );
		n5.createGroup( lastSlash < 0 ? "/" : normalized.substring( 0, lastSlash ) );

		final JsonObject json = new JsonObject();
		json.addProperty( "zarr_format", 3 );
		json.addProperty( "node_type", "array" );
		final JsonArray shape = new JsonArray();
		shape.add( n );
		json.add( "shape", shape );
		json.addProperty( "data_type", dataType );
		final JsonObject chunkGrid = new JsonObject();
		chunkGrid.addProperty( "name", "regular" );
		final JsonObject chunkGridConf = new JsonObject();
		final JsonArray chunkShape = new JsonArray();
		chunkShape.add( Math.max( n, 1 ) ); // chunk sizes must be strictly positive
		chunkGridConf.add( "chunk_shape", chunkShape );
		chunkGrid.add( "configuration", chunkGridConf );
		json.add( "chunk_grid", chunkGrid );
		final JsonObject chunkKeyEncoding = new JsonObject();
		chunkKeyEncoding.addProperty( "name", "default" );
		final JsonObject chunkKeyConf = new JsonObject();
		chunkKeyConf.addProperty( "separator", "/" );
		chunkKeyEncoding.add( "configuration", chunkKeyConf );
		json.add( "chunk_key_encoding", chunkKeyEncoding );
		json.add( "fill_value", fillValue );
		json.add( "codecs", codecs );
		json.add( "attributes", new JsonObject() );

		access.createDirectories( access.compose( n5.getURI(), normalized ) );
		access.write( access.compose( n5.getURI(), normalized, "zarr.json" ), ReadData.from( json.toString().getBytes( StandardCharsets.UTF_8 ) ) );
		return normalized;
	}

	/**
	 * Write a 1-dimensional Zarr v3 boolean dataset directly, bypassing
	 * n5-zarr, which cannot write the v3 {@code bool} data type (its {@link
	 * org.janelia.saalfeldlab.n5.zarr.v3.ZarrV3DataType} enum has no bool).
	 * GEFF uses bool datasets only for the {@code missing} arrays of
	 * optional properties.
	 * <p>
	 * The dataset is written as a single uncompressed chunk holding all
	 * values (missing arrays are at most one element per graph node, small
	 * enough for a single chunk), with the default {@code "/"} chunk key
	 * encoding, so it is a compliant Zarr v3 array that zarr-python reads.
	 *
	 * @param n5
	 *            the Zarr v3 writer
	 * @param dataset
	 *            path of the dataset relative to the container root
	 * @param missing
	 *            the missing flags, as a 1-dimensional imglib2 interval with
	 *            one element per graph element (non-zero is missing)
	 */
	static void writeV3BoolDataset(
			final ZarrV3KeyValueWriter n5,
			final String dataset,
			final RandomAccessibleInterval< UnsignedByteType > missing )
	{
		final long n = missing.dimension( 0 );
		final KeyValueAccess access = n5.getKeyValueAccess();
		final String normalized = writeV3ManualDatasetZarrJson( n5, dataset, n, "bool", new JsonPrimitive( false ), boolCodecs() );

		if ( n == 0 )
			return;

		// One chunk with all values: "c/0".
		final byte[] chunk = new byte[ ( int ) n ];
		final Cursor< UnsignedByteType > cursor = missing.cursor();
		int i = 0;
		while ( cursor.hasNext() )
			chunk[ i++ ] = cursor.next().get() != 0 ? ( byte ) 1 : ( byte ) 0;
		access.write( access.compose( n5.getURI(), normalized, "c", "0" ), ReadData.from( chunk ) );
	}

	/** The codecs of a hand-written bool dataset: the plain {@code bytes} codec. */
	private static JsonArray boolCodecs()
	{
		final JsonArray codecs = new JsonArray();
		final JsonObject bytesCodec = new JsonObject();
		bytesCodec.addProperty( "name", "bytes" );
		codecs.add( bytesCodec );
		return codecs;
	}

	/**
	 * Write a Zarr v3 string dataset, as the GEFF specification prescribes
	 * for string properties: a {@code data_type: "string"} array with the
	 * {@code vlen-utf8} codec, one single chunk, uncompressed. The chunk
	 * layout of {@code vlen-utf8} is: a uint32 holding the number of
	 * elements, then for each element a uint32 byte length followed by its
	 * UTF-8 bytes. Missing elements are written as empty strings; their
	 * missing-ness lives in the "missing" mask, written separately.
	 * <p>
	 * As for the bool arrays of the missing masks, n5-zarr cannot write this
	 * data type, so we write the container by hand.
	 */
	static void writeV3StringDataset(
			final ZarrV3KeyValueWriter n5,
			final String dataset,
			final StringProperty property )
	{
		final long n = property.numElements();
		final KeyValueAccess access = n5.getKeyValueAccess();
		final JsonArray codecs = new JsonArray();
		final JsonObject vlenCodec = new JsonObject();
		vlenCodec.addProperty( "name", "vlen-utf8" );
		codecs.add( vlenCodec );
		final String normalized = writeV3ManualDatasetZarrJson( n5, dataset, n, "string", new JsonPrimitive( "" ), codecs );

		if ( n == 0 )
			return;

		// One chunk with all values: "c/0". vlen-utf8 layout: the number of
		// elements as a little-endian uint32, then per element its byte
		// length as a little-endian uint32, then the UTF-8 bytes.
		// Missing elements are written as empty strings.
		property.elementIndex().set( 0 );
		int total = 4;
		for ( long i = 0; i < n; i++ )
		{
			property.elementIndex().set( i );
			final int len = property.isMissing() ? 0 : property.getAt().getBytes( StandardCharsets.UTF_8 ).length;
			total += 4 + len;
		}
		final byte[] chunk = new byte[ total ];
		int offset = 0;
		putUint32( chunk, offset, n );
		offset += 4;
		for ( long i = 0; i < n; i++ )
		{
			property.elementIndex().set( i );
			final byte[] bytes = property.isMissing()
					? new byte[ 0 ]
					: property.getAt().getBytes( StandardCharsets.UTF_8 );
			putUint32( chunk, offset, bytes.length );
			offset += 4;
			System.arraycopy( bytes, 0, chunk, offset, bytes.length );
			offset += bytes.length;
		}
		access.write( access.compose( n5.getURI(), normalized, "c", "0" ), ReadData.from( chunk ) );
	}

	private static void putUint32( final byte[] buffer, final int offset, final long value )
	{
		buffer[ offset ] = ( byte ) ( value & 0xff );
		buffer[ offset + 1 ] = ( byte ) ( ( value >> 8 ) & 0xff );
		buffer[ offset + 2 ] = ( byte ) ( ( value >> 16 ) & 0xff );
		buffer[ offset + 3 ] = ( byte ) ( ( value >> 24 ) & 0xff );
	}
}
