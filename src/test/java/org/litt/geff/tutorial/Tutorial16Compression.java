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
package org.litt.geff.tutorial;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.apache.commons.io.FileUtils;
import org.janelia.saalfeldlab.n5.GzipCompression;
import org.janelia.saalfeldlab.n5.N5Reader;
import org.janelia.saalfeldlab.n5.N5Writer;
import org.litt.geff.GeffException;
import org.litt.geff.io.GeffPropertyWriter;
import org.litt.geff.io.IoUtils;
import org.litt.geff.io.PropertyReader;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.GeffProperty;

import net.imglib2.type.numeric.integer.UnsignedIntType;
import net.imglib2.type.numeric.real.DoubleType;

/**
 * Tutorial step 16: compression and chunking.
 * <p>
 * So far, every sample we wrote was laid on disk the same way: one dataset per
 * property, uncompressed, holding all its values in a single chunk. For real
 * graphs this is wasteful: uncompressed doubles are large, and a single chunk
 * means the reader decodes the whole array even when it wants one node. This
 * step shows the two knobs that control the layout: the <em>chunk size</em>,
 * and the <em>compression</em>. Both are passed to the writer, and neither
 * changes anything on the read side.
 * <p>
 * We write the same graph three times (raw, gzipped, then chunked and gzipped),
 * compare what lands on disk, and read the last variant back to verify that the
 * reading side is unchanged.
 */
public class Tutorial16Compression
{

	record Cell( long id, double x, double y, int trackId )
	{}

	public static final void main( final String[] args ) throws IOException, GeffException
	{
		final Path path = Tutorial01MinimalGraph.tutorialDir.resolve( "compressed.zarr" );

		// ------------------------------------------------------------------------
		// Our data: 50,000 cells along a sine track, in runs of 1,000 tracks.
		// ------------------------------------------------------------------------
		final int numCells = 50_000;
		final List< Cell > cells = new ArrayList<>( numCells );
		for ( int i = 0; i < numCells; i++ )
		{
			cells.add( new Cell(
					i,
					10. * i / numCells,
					Math.sin( 2. * Math.PI * i / 1_000. ),
					i / 1_000 ) );
		}

		final GeffPropertyWriter< Cell > writer = new GeffPropertyWriter<>( cells, ElementType.NODE );
		writer.id( Cell::id )
				.add( "x", Cell::x )
				.add( "y", Cell::y )
				.add( "track_id", Cell::trackId );

		/*
		 * The default: no compression, everything in a single chunk. The
		 * uncompressed writer is what all the previous tutorials wrote.
		 */
		final Path rawPath = Tutorial01MinimalGraph.tutorialDir.resolve( "compressed-raw.tmp.zarr" );
		FileUtils.deleteDirectory( rawPath.toFile() );
		try (N5Writer n5 = IoUtils.createZarrWriter( rawPath.toString() ))
		{
			writer.write( n5 );
			writer.newMetadataBuilder().build().write( n5 );
		}

		/*
		 * Compression only: the gzip codec is applied to every numeric dataset
		 * of the graph. The writer takes any N5 compression; n5-zarr translates
		 * it to the Zarr v3 codecs gzip, zlib, blosc or zstd.
		 */
		final Path gzipPath = Tutorial01MinimalGraph.tutorialDir.resolve( "compressed-gzip.tmp.zarr" );
		FileUtils.deleteDirectory( gzipPath.toFile() );
		try (N5Writer n5 = IoUtils.createZarrWriter( gzipPath.toString() ))
		{
			writer.write( n5, new GzipCompression(), 0 );
			writer.newMetadataBuilder().build().write( n5 );
		}

		/*
		 * Compression and chunking: chunks of 8,192 elements along the element
		 * dimension, each compressed with gzip. The chunk size is given in
		 * elements along the <em>element</em> dimension, which is the last one
		 * in imglib2 convention (the first one in the numpy convention of the
		 * Zarr file). With 50,000 nodes this yields 7 chunks per dataset.
		 */
		FileUtils.deleteDirectory( path.toFile() );
		try (N5Writer n5 = IoUtils.createZarrWriter( path.toString() ))
		{
			writer.write( n5, new GzipCompression(), 8192 );
			writer.newMetadataBuilder().build().write( n5 );
		}

		// ------------------------------------------------------------------------
		// Compare what landed on disk.
		// ------------------------------------------------------------------------
		System.out.println( "Container sizes:" );
		System.out.println( "  raw:            " + containerSize( rawPath ) / 1024 + " kB" );
		System.out.println( "  gzip:           " + containerSize( gzipPath ) / 1024 + " kB" );
		System.out.println( "  gzip + chunked: " + containerSize( path ) / 1024 + " kB" );

		// The chunked variant stores one file per chunk per dataset.
		try (Stream< Path > chunks = Files.list( path.resolve( "nodes/props/track_id/values/c" ) ))
		{
			System.out.println( "Chunk files of nodes/props/track_id/values: " + chunks.count() );
		}

		// The codecs land in the zarr.json of each dataset.
		System.out.println( "\nzarr.json of nodes/props/x/values:" );
		System.out.println( Files.readString( path.resolve( "nodes/props/x/values/zarr.json" ) ) );

		// Housekeeping: the two comparison variants are not part of the sample.
		FileUtils.deleteDirectory( rawPath.toFile() );
		FileUtils.deleteDirectory( gzipPath.toFile() );

		// ------------------------------------------------------------------------
		// Read the chunked and compressed graph back: nothing changes.
		// ------------------------------------------------------------------------
		try (N5Reader n5 = IoUtils.openZarrReader( path.toString() ))
		{
			final GeffProperties nodeProps = PropertyReader.loadProperties( n5, ElementType.NODE );
			nodeProps.elementIndex().set( 42_000 );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< DoubleType > y = ( GeffProperty< DoubleType > ) nodeProps.properties().get( "y" );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< UnsignedIntType > trackId = ( GeffProperty< UnsignedIntType > ) nodeProps.properties().get( "track_id" );
			System.out.println( "\nCell 42000: y = " + y.getAt().get() + ", track_id = " + trackId.getAt().get() );
		}
	}

	private static long containerSize( final Path path ) throws IOException
	{
		try (Stream< Path > files = Files.walk( path ))
		{
			return files.filter( Files::isRegularFile ).mapToLong( p -> {
				try
				{
					return Files.size( p );
				}
				catch ( final IOException e )
				{
					return 0L;
				}
			} ).sum();
		}
	}
}
