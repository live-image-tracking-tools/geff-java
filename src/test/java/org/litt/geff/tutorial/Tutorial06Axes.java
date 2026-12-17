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
import org.litt.geff.GeffAxis;
import org.litt.geff.GeffDisplayHints;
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
 * Tutorial step 6: axes metadata, or how to declare what the numbers of a
 * tracking results mean physically.
 * <p>
 * GEFF exists to store and represent data from tracking objects in time-lapse
 * sequences: the nodes of the graph are detections, their spatial position is a
 * property, and the acquisition time is another one. But a bare {@code x}
 * property says nothing about what unit its values are expressed in, and a bare
 * {@code t} says nothing about how much real time separates two acquisitions.
 * The <em>axes</em> metadata is where this is declared: it names the
 * spatio-temporal properties of the graph and gives them a type and a unit. The
 * property values are stored in physical units, and the axis states which one.
 */
public class Tutorial06Axes
{

	/**
	 * A detection in a 2D time-lapse movie. The {@code x} and {@code y}
	 * coordinates are in micrometers, and {@code t} is the acquisition time in
	 * seconds: the physical units, as one gets from a calibrated tracking.
	 */
	record Spot( long id, double x, double y, double t )
	{}

	public static final void main( final String[] args ) throws IOException, GeffException
	{
		final Path path = Tutorial01MinimalGraph.tutorialDir.resolve( "time-lapse.zarr" );

		// Delete any previous run's output.
		FileUtils.deleteDirectory( path.toFile() );

		final List< Spot > spots = List.of(
				new Spot( 0, 10.5, 20.5, 5.0 ),
				new Spot( 1, 12.0, 21.0, 5.0 ),
				new Spot( 2, 11.0, 20.8, 5.7 ),
				new Spot( 3, 12.5, 21.5, 5.7 ) );

		// ------------------------------------------------------------------------
		// Write the nodes.
		// ------------------------------------------------------------------------
		final GeffPropertyWriter< Spot > writer = new GeffPropertyWriter<>( spots, ElementType.NODE );
		writer.id( Spot::id )
				.add( "x", Spot::x )
				.add( "y", Spot::y )
				.add( "t", Spot::t );

		/*
		 * The axes are declared in the metadata. An axis has a name, a type
		 * (space, time or channel) and a unit. Its name is not decorative: it
		 * must match the identifier of a property of the graph, for this
		 * property is the one that carries the position along this axis.
		 *
		 * Our values are stored in physical units, so the axis just states
		 * which one. The bounds are optional: they describe the extent of the
		 * movie in the axis unit, here the 204.8 micrometers of the field of
		 * view and the 6.3 seconds of acquisition.
		 */
		final GeffAxis x = GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER, 0., 204.8 );
		final GeffAxis y = GeffAxis.createSpaceAxis( "y", GeffAxis.UNIT_MICROMETER, 0., 204.8 );
		final GeffAxis t = GeffAxis.createTimeAxis( "t", GeffAxis.UNIT_SECOND, 5., 11.3 );

		/*
		 * The display hints tell a viewer how to display the graph: which axis
		 * to use for the horizontal and vertical dimensions, and which one for
		 * time. The horizontal and vertical hints are mandatory.
		 */
		final GeffMetadata metadata = writer.newMetadataBuilder()
				.axes( x, y, t )
				.displayHints( new GeffDisplayHints( "x", "y", null, "t" ) )
				.build();

		// Write everything.
		try (N5Writer n5 = IoUtils.createZarrWriter( path.toString() ))
		{
			writer.write( n5 );
			metadata.write( n5 );
		}

		// ------------------------------------------------------------------------
		// Read the graph back.
		// ------------------------------------------------------------------------
		try (N5Reader n5 = IoUtils.openZarrReader( path.toString() ))
		{
			final GeffMetadata readMetadata = GeffMetadata.readFromZarr( path.toString() );

			System.out.println( "Axes (in declaration order):" );
			for ( final GeffAxis axis : readMetadata.getGeffAxes() )
			{
				final StringBuilder sb = new StringBuilder(
						" - " + axis.getName() + " (" + axis.getType() + "), unit: " + axis.getUnit() );
				if ( axis.hasBounds() )
					sb.append( ", bounds: [" + axis.getMin() + ", " + axis.getMax() + "]" );
				System.out.println( sb );
			}
			System.out.println( "Display hints: " + readMetadata.getDisplayHints() );

			// Load the properties. The axes are pure metadata: they are not
			// needed to load or read the values, only to interpret them.
			final GeffProperties nodeProps = PropertyReader.loadProperties( n5, ElementType.NODE );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< DoubleType > xProp = ( GeffProperty< DoubleType > ) nodeProps.properties().get( "x" );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< DoubleType > yProp = ( GeffProperty< DoubleType > ) nodeProps.properties().get( "y" );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< DoubleType > tProp = ( GeffProperty< DoubleType > ) nodeProps.properties().get( "t" );

			System.out.println( "\nIterating over the detections:" );
			for ( int i = 0; i < nodeProps.numElements(); i++ )
			{
				nodeProps.elementIndex().set( i );
				System.out.println( " - spot " + nodeProps.id().getAt().getInteger()
						+ ": x=" + xProp.getAt().get() + " " + readMetadata.getGeffAxes().get( 0 ).getUnit()
						+ ", y=" + yProp.getAt().get() + " " + readMetadata.getGeffAxes().get( 1 ).getUnit()
						+ ", t=" + tProp.getAt().get() + " " + readMetadata.getGeffAxes().get( 2 ).getUnit() );
			}
		}
	}
}
