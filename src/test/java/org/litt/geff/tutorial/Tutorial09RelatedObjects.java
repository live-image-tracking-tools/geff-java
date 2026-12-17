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
import org.litt.geff.GeffException;
import org.litt.geff.GeffMetadata;
import org.litt.geff.RelatedObject;
import org.litt.geff.RelatedObjects;
import org.litt.geff.io.GeffPropertyWriter;
import org.litt.geff.io.IoUtils;
import org.litt.geff.io.PropertyReader;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.GeffProperty;

import net.imglib2.type.numeric.integer.UnsignedIntType;
import net.imglib2.type.numeric.real.DoubleType;

/**
 * Tutorial step 9: related objects, or how to link a graph to its segmentation.
 * <p>
 * A graph of detections is rarely alone: it usually belongs to a dataset that
 * also holds the raw image and the segmentation it was computed on. The masks
 * themselves are too bulky to live in the graph. The GEFF specification does
 * not define a mask shape but it defines how to point at them: the special
 * {@code seg_id} node property stores the label of each node in a label image,
 * and the {@code related_objects} metadata declares where the image is and
 * which property holds the labels. This tutorial wires the two together.
 */
public class Tutorial09RelatedObjects
{

	/**
	 * A detection in a 2D time-lapse, with the label it belongs to in the
	 * segmentation. Label values are not unique across time: two detections of
	 * different frames can carry the same label, for they belong to different
	 * objects of the segmentation (one per frame).
	 */
	record Cell( long id, double x, double y, int t, int segId )
	{}

	public static final void main( final String[] args ) throws IOException, GeffException
	{
		final Path path = Tutorial01MinimalGraph.tutorialDir.resolve( "related-objects.zarr" );

		// Delete any previous run's output.
		FileUtils.deleteDirectory( path.toFile() );

		// ------------------------------------------------------------------------
		// Our data: 4 detections over 2 frames, each with the label of the
		// object it belongs to. Note the repeated labels: the object 1 of
		// frame 0 and the object 1 of frame 1 are different objects, both
		// labeled 1 in their frame of the segmentation.
		// ------------------------------------------------------------------------
		final List< Cell > cells = List.of(
				new Cell( 0, 10.5, 20.5, 0, 1 ),
				new Cell( 1, 40.0, 21.0, 0, 2 ),
				new Cell( 2, 11.0, 20.8, 1, 1 ),
				new Cell( 3, 41.0, 21.5, 1, 3 ) );

		// ------------------------------------------------------------------------
		// Write the nodes.
		// ------------------------------------------------------------------------
		final GeffPropertyWriter< Cell > writer = new GeffPropertyWriter<>( cells, ElementType.NODE );
		writer.id( Cell::id )
				.add( "x", Cell::x )
				.add( "y", Cell::y )
				.add( "t", Cell::t )
				.add( "seg_id", Cell::segId );

		/*
		 * The related objects are declared in the metadata. Their paths are
		 * relative to the geff group, and the convention is that they live as
		 * siblings of the geff group within a shared top-level zarr group: the
		 * raw image, the segmentation it was computed on, ... Here we declare
		 * the segmentation and the raw image, exactly like the example of the
		 * specification.
		 */
		final GeffMetadata metadata = writer.newMetadataBuilder()
				.axes(
						GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER ),
						GeffAxis.createSpaceAxis( "y", GeffAxis.UNIT_MICROMETER ),
						GeffAxis.createTimeAxis( "t", GeffAxis.UNIT_FRAME ) )
				.relatedObjects( new RelatedObjects()
						.image( "../raw/" )
						.labels( "../segmentation/", "seg_id" ) )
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
			System.out.println( "Related objects:" );
			for ( final RelatedObject ro : readMetadata.getRelatedObjects().getObjects() )
			{
				System.out.println( " - type: " + ro.getType() + ", path: " + ro.getPath()
						+ ", node prop: " + ro.getNodeProp() );
			}

			/*
			 * The declared paths are relative to the geff group. Here the geff
			 * group is the container root, so resolve() keeps the leading
			 * "..": the label image and the raw image sit NEXT TO the
			 * container, in samples/tutorial/ — a geff group nested inside a
			 * shared top-level zarr group would resolve them to siblings
			 * inside it (see step 10).
			 */
			final RelatedObject labelsRo = readMetadata.getRelatedObjects().getLabels().get( 0 );
			System.out.println( "The segmentation resolves to: " + labelsRo.resolve( null ) );

			/*
			 * The seg_id property is what links the nodes to the labels of the
			 * label image: node i belongs to the object of label seg_id(i) in
			 * the frame of time t(i). The labels are scoped per time point: the
			 * specification states they do not need to be unique across time.
			 * And if the seg_id property is absent, the graph is simply not
			 * associated with a segmentation.
			 */
			final GeffProperties nodeProps = PropertyReader.loadProperties( n5, ElementType.NODE );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< DoubleType > xProp = ( GeffProperty< DoubleType > ) nodeProps.properties().get( "x" );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< DoubleType > yProp = ( GeffProperty< DoubleType > ) nodeProps.properties().get( "y" );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< UnsignedIntType > tProp = ( GeffProperty< UnsignedIntType > ) nodeProps.properties().get( "t" );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< UnsignedIntType > segIdProp = ( GeffProperty< UnsignedIntType > ) nodeProps.properties().get( "seg_id" );

			System.out.println( "\nIterating over the detections:" );
			for ( int i = 0; i < nodeProps.numElements(); i++ )
			{
				nodeProps.elementIndex().set( i );
				System.out.println( " - cell " + nodeProps.id().getAt().getInteger()
						+ ": x=" + xProp.getAt().get()
						+ ", y=" + yProp.getAt().get()
						+ ", t=" + tProp.getAt().get()
						+ " -> label " + segIdProp.getAt().get() );
			}
		}
	}
}
