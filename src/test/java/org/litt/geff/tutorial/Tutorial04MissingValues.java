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
import java.util.function.LongSupplier;
import java.util.function.Supplier;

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
import org.litt.geff.props.Maybe;
import org.litt.geff.props.Suppliers;

import net.imglib2.type.numeric.real.DoubleType;

/**
 * Tutorial step 4: optional properties, or how to say "this node has no
 * radius".
 * <p>
 * In the previous step, every node had a sphere radius. Sometimes in practice,
 * the data is often incomplete: some nodes have no radius measured yet, and
 * writing 0 or -1 as a stand-in would corrupt the meaning of the data. GEFF
 * handles this with <em>optional</em> properties: a property can declare a
 * subset of elements for which it is missing. In geff-java, this is expressed
 * with the {@link Maybe} family of accessors.
 */
public class Tutorial04MissingValues
{

	/**
	 * A 3D point, whose radius may be missing, in which case it is
	 * {@code null}.
	 */
	record Point( long id, double x, double y, double z, Double radius )
	{}

	public static final void main( final String[] args ) throws IOException, GeffException
	{
		final Path path = Tutorial01MinimalGraph.tutorialDir.resolve( "spheres-missing.zarr" );

		// Delete any previous run's output.
		FileUtils.deleteDirectory( path.toFile() );

		// ------------------------------------------------------------------------
		// Three 3D points; the middle one has no radius yet.
		// ------------------------------------------------------------------------
		final List< Point > points = List.of(
				new Point( 0, 1., 2., 3., 0.5 ),
				new Point( 1, 4., 5., 6., null ), // no radius!
				new Point( 2, 7., 8., 9., 0.7 ) );

		// ------------------------------------------------------------------------
		// Write the nodes.
		// ------------------------------------------------------------------------
		/*
		 * The registration code is unchanged from step 3 — including the
		 * radius. Because the record stores the radius as a boxed `Double`, the
		 * writer picks the nullable overload automatically: a null radius is
		 * recorded as a missing value, and a missing mask flags the nodes
		 * without a value.
		 */
		final GeffPropertyWriter< Point > nodeWriter = new GeffPropertyWriter<>( points, ElementType.NODE );
		nodeWriter.id( Point::id )
				.add( "x", Point::x )
				.add( "y", Point::y )
				.add( "z", Point::z )
				.add( "radius", Point::radius );

		/*
		 * The sphere shape is tagged with the same one-liner as in step 3.
		 * Nothing sphere-specific is needed for the missing values: a sphere is
		 * allowed to have no radius on some of its nodes.
		 */
		final GeffMetadata metadata = GeffMetadata.builder()
				.fillFrom( nodeWriter )
				.sphere( "radius" )
				.build();

		// Write everything.
		try (N5Writer n5 = IoUtils.createZarrWriter( path.toString() ))
		{
			nodeWriter.write( n5 );
			metadata.write( n5 );
		}

		// ------------------------------------------------------------------------
		// Read the graph back.
		// ------------------------------------------------------------------------
		try (N5Reader n5 = IoUtils.openZarrReader( path.toString() ))
		{
			final GeffMetadata readMetadata = GeffMetadata.readFromZarr( path.toString() );
			System.out.println( "GEFF version: " + readMetadata.getGeffVersion() );
			System.out.println( "Directed graph? " + readMetadata.isDirected() );

			final GeffProperties nodeProps = PropertyReader.loadProperties( n5, ElementType.NODE );
			System.out.println( "Node properties (id excluded): " + nodeProps.properties().keySet() );

			/*
			 * Reading an optional property: cast it to the imglib2 type
			 * matching the Zarr dtype (DoubleType here), wrap it in a Maybe
			 * supplier, and test isPresent() per element. The element index is
			 * shared, as before.
			 */
			@SuppressWarnings( "unchecked" )
			final GeffProperty< DoubleType > radiusProp = ( GeffProperty< DoubleType > ) nodeProps.properties().get( "radius" );
			System.out.println( "Is the radius property optional? " + radiusProp.isOptional() );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< DoubleType > xProp = ( GeffProperty< DoubleType > ) nodeProps.properties().get( "x" );
			System.out.println( "Is the x property optional? " + xProp.isOptional() );

			final Supplier< Maybe.MaybeDouble > radius = Suppliers.asMaybeDoubleSupplier( radiusProp );
			final LongSupplier id = Suppliers.asLongSupplier( nodeProps.id() );
			System.out.println( "\nIterating over the nodes:" );
			for ( int i = 0; i < nodeProps.numElements(); i++ )
			{
				nodeProps.elementIndex().set( i );
				final Maybe.MaybeDouble r = radius.get();
				System.out.println( " - node " + id.getAsLong() + ": radius = " + ( r.isPresent() ? "" + r.get() : "(missing)" ) );
			}
		}
	}
}
