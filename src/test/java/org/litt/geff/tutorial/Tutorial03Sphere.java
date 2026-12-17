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

/**
 * Tutorial step 3: specify a shape for nodes.
 * <p>
 * In GEFF, some properties can be used to represent the shape of objects. For
 * example, a node can be represented as a point, a sphere, an ellipsoid, a 2D
 * polygon or a 3D mesh, and special fields in the metadata are used to indicate
 * which properties are used for the shape. This tutorial introduces the most
 * simple shape: the sphere.
 */
public class Tutorial03Sphere
{

	// A 3D point, that can have a radius.
	record Point( long id, double x, double y, double z, double radius )
	{}

	public static final void main( final String[] args ) throws IOException, GeffException
	{
		final Path path = Tutorial01MinimalGraph.tutorialDir.resolve( "spheres.zarr" );

		// Delete any previous run's output.
		FileUtils.deleteDirectory( path.toFile() );

		// ------------------------------------------------------------------------
		// Three 3D points with a radius property.
		// ------------------------------------------------------------------------
		final List< Point > points = List.of(
				new Point( 0, 1., 2., 3., 0.5 ),
				new Point( 1, 4., 5., 6., 1. ),
				new Point( 2, 7., 8., 9., 0.7 ) );

		// ------------------------------------------------------------------------
		// Write the nodes.
		// ------------------------------------------------------------------------
		final GeffPropertyWriter< Point > nodeWriter = new GeffPropertyWriter<>( points, ElementType.NODE );
		nodeWriter.id( Point::id )
				.add( "x", Point::x )
				.add( "y", Point::y )
				.add( "z", Point::z )
				.add( "radius", Point::radius ); // a scalar property on nodes

		/*
		 * Metadata.
		 *
		 * The sphere shape is specified by tagging a specific property in the
		 * metadata. When we want to specify that nodes have the shape of a
		 * sphere, we must specify the name of a property, that is scalar, that
		 * must be non-negative, and that contains the values of the sphere
		 * radius.
		 *
		 * This is done by calling the `sphere()` method on the metadata
		 * builder, and passing the name of the property to use for the radius.
		 */
		final GeffMetadata metadata = GeffMetadata.builder()
				.fillFrom( nodeWriter )
				.sphere( "radius" )
				.build();

		// Write everything .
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

			// Do we have a sphere shape for nodes?
			System.out.println( "Property to use for the sphere shape: " + readMetadata.getSphere() );
		}
	}
}
