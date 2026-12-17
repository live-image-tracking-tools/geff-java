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
import org.litt.geff.props.FunctionTypes.ToDoubleArrayFunction;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.GeffProperty;

import net.imglib2.type.numeric.real.DoubleType;

/**
 * Tutorial step 5: variable-length properties, or how to say "this node has an
 * outline made of 3 points, that one of 4".
 * <p>
 * So far, all the properties we wrote were <em>fixed-length</em>: the same
 * amount of data for every node or edge. In practice, one often needs
 * properties that hold a different number of values per element: the polygon
 * outline of a cell, the spikes of a neuron, the contour of a nucleus... GEFF
 * calls these <em>variable-length</em> properties. In Java-GEFF they are
 * expressed with plain array accessors (returning {@code null} for elements
 * with no value), and one extra argument to {@code add()} that tells the writer
 * how to derive the per-element shape from the object.
 */
public class Tutorial05VarLength
{

	/**
	 * A 2D cell with a polygon outline. The outline is a flat array of
	 * {@code n_points * 2} doubles: x0, y0, x1, y1, ... It may be missing (a
	 * {@code null} array), in which case the cell has no outline.
	 */
	record Cell( long id, double x, double y, double[] outline )
	{}

	public static final void main( final String[] args ) throws IOException, GeffException
	{
		final Path path = Tutorial01MinimalGraph.tutorialDir.resolve( "polygons.zarr" );

		// Delete any previous run's output.
		FileUtils.deleteDirectory( path.toFile() );

		// ------------------------------------------------------------------------
		// Three 2D cells with polygon outlines of different sizes.
		// The third cell has no outline at all.
		// ------------------------------------------------------------------------
		final List< Cell > cells = List.of(
				new Cell( 0, 10., 10., new double[] { 11, 10, 10, 12, 9, 11 } ),
				// a triangle: 3 points
				new Cell( 1, 20., 20., new double[] { 21, 20, 21, 22, 19, 22, 19, 20 } ),
				// a square: 4 points
				new Cell( 2, 30., 30., null ) ); // no outline! -> missing

		// ------------------------------------------------------------------------
		// Write the nodes.
		// ------------------------------------------------------------------------
		/*
		 * The outline is registered as a var-length property: the accessor
		 * returns the flat array of the element, and two extra arguments tell
		 * the writer what to do with it:
		 *
		 * - the number of dimensions of the per-element array (2 here: the
		 * outline is a list of points, each point having 2 coordinates),
		 * 
		 * - a dims function that returns the shape of the per-element array for
		 * one object, in numpy order: {n_points, n_coordinates}.
		 *
		 * The accessor is nullable: a {@code null} array means the outline is
		 * missing for that cell (it is recorded in the missing mask). The dims
		 * function is NOT called for missing cells, so it does not need to
		 * handle null. A zero-length array would mean the cell is present with
		 * an empty outline.
		 */
		final GeffPropertyWriter< Cell > nodeWriter = new GeffPropertyWriter<>( cells, ElementType.NODE );
		final ToDoubleArrayFunction< Cell > outlineAccessor = Cell::outline;
		nodeWriter.id( Cell::id )
				.add( "x", Cell::x )
				.add( "y", Cell::y )
				.add( "outline", // prop name
						outlineAccessor, // data provider
						2, // dimensionality: 2D
						c -> new long[] { c.outline().length / 2, 2 } );
		// how to get the size of the 2D array: [ N (N points), 2(x,y) ]

		/*
		 * The polygon shape is tagged in the metadata with the outline
		 * property, exactly like the sphere in step 3. The axes must be
		 * declared: the polygon validator checks that the points have as many
		 * coordinates as there are spatial axes.
		 */
		final GeffMetadata metadata = GeffMetadata.builder()
				.fillFrom( nodeWriter )
				.polygon( "outline" )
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
			System.out.println( "Property to use for the polygon shape: " + readMetadata.getPolygon() );

			final GeffProperties nodeProps = PropertyReader.loadProperties( n5, ElementType.NODE );
			System.out.println( "Node properties (id excluded): " + nodeProps.properties().keySet() );

			@SuppressWarnings( "unchecked" )
			final GeffProperty< DoubleType > outline = ( GeffProperty< DoubleType > ) nodeProps.properties().get( "outline" );
			// A var-length property exposes one array of values per element:
			System.out.println( "Is the outline property var-length? " + outline.isVarlength() );
			System.out.println( "Is the outline property optional? " + outline.isOptional() );

			System.out.println( "\nIterating over the cells:" );
			for ( int i = 0; i < nodeProps.numElements(); i++ )
			{
				nodeProps.elementIndex().set( i );
				if ( outline.isMissing() )
				{
					System.out.println( " - cell " + nodeProps.id().getAt().getInteger() + ": (no outline)" );
					continue;
				}
				/*
				 * The per-element values are exposed as an imglib2 array with
				 * dims (n_coordinates, n_points): dimension 0 holds the 2
				 * coordinates, dimension 1 the points. getAt( c, p ) returns
				 * the c-th coordinate of the p-th point.
				 */
				final long nPoints = outline.values().dimension( 1 );
				final StringBuilder sb = new StringBuilder();
				for ( int p = 0; p < nPoints; p++ )
				{
					if ( p > 0 )
						sb.append( " -> " );
					sb.append( "(" )
							.append( outline.getAt( 0, p ).get() )
							.append( "," )
							.append( outline.getAt( 1, p ).get() )
							.append( ")" );
				}
				System.out.println( " - cell " + nodeProps.id().getAt().getInteger()
						+ ": outline with " + nPoints + " points: " + sb );
			}
		}
	}
}
