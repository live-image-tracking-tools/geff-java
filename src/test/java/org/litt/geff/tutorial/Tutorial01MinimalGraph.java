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
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import org.apache.commons.io.FileUtils;
import org.janelia.saalfeldlab.n5.N5Reader;
import org.janelia.saalfeldlab.n5.N5Writer;
import org.litt.geff.GeffException;
import org.litt.geff.GeffMetadata;
import org.litt.geff.io.GeffPropertyWriter;
import org.litt.geff.io.IoUtils;
import org.litt.geff.io.PropertyReader;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.GeffProperty;

import net.imglib2.type.numeric.real.DoubleType;

/**
 * Tutorial step 1: save and read back the minimal graph.
 */
public class Tutorial01MinimalGraph
{

	static final Path tutorialDir = Path.of( "samples/tutorial" );

	/** The client's data model: just a point with an id and 2 coordinates. */
	record Point( long id, double x, double y )
	{}

	public static final void main( final String[] args ) throws IOException, GeffException
	{
		final Path path = tutorialDir.resolve( "minimal.zarr" );

		// Delete any previous run's output.
		FileUtils.deleteDirectory( path.toFile() );

		// ------------------------------------------------------------------------
		// Our data: 3 points: id (int), x (double), y (double)
		// ------------------------------------------------------------------------
		final List< Point > points = List.of(
				new Point( 0, 1., 2. ),
				new Point( 1, 4., 5. ),
				new Point( 2, 7., 8. ) );

		// ------------------------------------------------------------------------
		// Write the graph to a Zarr container.
		// ------------------------------------------------------------------------
		/*
		 * We will use a GeffPropertyWriter. It needs to know what to write,
		 * and how to serialize it. First, what to write is defined the
		 * collection of objects, and by the type of graph objects (nodes or
		 * edges).
		 *
		 * How to serialize the objects is defined by a set of accessors.
		 * The accessors are functions that take an object and return a
		 * value. The writer will call the accessors for each object, and
		 * write the returned values as properties.
		 */
		final GeffPropertyWriter< Point > writer = new GeffPropertyWriter<>( points, ElementType.NODE );
		writer.id( Point::id ) // mandatory: the node ids
				.add( "x", Point::x ) // scalar property
				.add( "y", Point::y ); // scalar property
		/*
		 * The writer writes property datasets. Graph-level metadata (geff
		 * version, directed, ...) is written separately — but the writer
		 * knows everything needed for the property manifest, so it can
		 * pre-fill a metadata builder for you: the geff_version (the version
		 * of the GEFF specification this library implements), the graph
		 * directedness (directed by default, for us it is undirected, so we
		 * amend it), and the property manifest derived from the properties we
		 * just registered, with their effective dtype.
		 *
		 * We build the metadata before opening the container, so that both
		 * writes happen in a single try-with-resources block below.
		 */
		final GeffMetadata metadata = writer.newMetadataBuilder()
				.directed( false )
				.build();

		/*
		 * Write everything over the same container: the property datasets
		 * first, then the metadata. Note that the metadata is what a reader
		 * uses to discover the properties, so it must be written before any
		 * reader opens the container (readers cache the attributes at open
		 * time).
		 */
		try (N5Writer n5 = IoUtils.createZarrWriter( path.toString() ))
		{
			writer.write( n5 ); // Perform the write of the property datasets.
			metadata.write( n5 ); // Write the geff attribute over the same container.
		}

		// ------------------------------------------------------------------------
		// Read the graph back.
		// ------------------------------------------------------------------------
		try (N5Reader n5 = IoUtils.openZarrReader( path.toString() ))
		{
			final GeffMetadata readMetadata = GeffMetadata.readFromZarr( path.toString() );
			System.out.println( "GEFF version: " + readMetadata.getGeffVersion() );
			System.out.println( "Directed graph? " + readMetadata.isDirected() );

			// Properties are discovered from the metadata we just wrote.
			final GeffProperties props = PropertyReader.loadProperties( n5, ElementType.NODE );
			final Set< String > keys = props.properties().keySet();
			System.out.println( "Number of properties (id excluded): " + keys.size() );
			System.out.println( "\nProperties (id excluded):" );
			for ( final String key : keys )
			{
				final GeffProperty< Object > p = props.property( key );
				System.out.println( " - property: " + key );
				System.out.println( "     - identifier: " + p.identifier() );
				// Note that the our double property is read back as DoubleType,
				// the imglib2 type that matches the Zarr dtype:
				System.out.println( "     - type: " + p.type().getClass() );
				// We did not write any "missing" array, so the property is not
				// optional.
				System.out.println( "     - optional? " + p.isOptional() );
				// Scalar properties are fixed-length.
				System.out.println( "     - varlength? " + p.isVarlength() );
				// The number of elements is the number of nodes in the graph.
				System.out.println( "     - numElements: " + p.numElements() );
				// For scalar properties, numDimensions() is 0.
				System.out.println( "     - numDimensions: " + p.numDimensions() );
			}
			System.out.println( "\nThe id property:" );
			final GeffProperty< ? > idProp = props.id();
			System.out.println( "     - identifier: " + idProp.identifier() );
			/*
			 * Since the id of our Point was a long, it is saved as a '<u8'
			 * (uint64) and deserialized as an imglib2 UnsignedLongType.
			 */
			System.out.println( "     - type: " + idProp.type().getClass() );
			System.out.println( "     - optional? " + idProp.isOptional() );
			System.out.println( "     - varlength? " + idProp.isVarlength() );
			System.out.println( "     - numElements: " + idProp.numElements() );
			System.out.println( "     - numDimensions: " + idProp.numDimensions() );

			System.out.println( "\nIterating over all values" );
			// The properties were written as float64: cast once to the
			// imglib2 type that matches the Zarr dtype.
			@SuppressWarnings( "unchecked" )
			final GeffProperty< DoubleType > x = ( GeffProperty< DoubleType > ) props.properties().get( "x" );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< DoubleType > y = ( GeffProperty< DoubleType > ) props.properties().get( "y" );
			for ( int i = 0; i < props.numElements(); i++ )
			{
				/*
				 * The index of the current element is common to all properties.
				 * Setting it will change the content of the the content of the
				 * values returned by getAt() for all properties, so we just
				 * move the index once.
				 */
				props.elementIndex().set( i );
				// Now all prop values are available for the current element.
				System.out.println( " - point "
						+ props.id().getAt().getInteger()
						+ ": x=" + x.getAt().get()
						+ ", y=" + y.getAt().get() );
			}
		}
	}
}
