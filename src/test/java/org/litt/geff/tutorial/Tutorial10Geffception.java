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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
 * Tutorial step 10: GEFFception, or how to nest whole geff graphs inside one
 * another, following the tracking conventions of the specification.
 * <p>
 * Some properties are computed for an entire tracklet or lineage rather than
 * for an individual node. Instead of duplicating them on every node, GEFF
 * supports nesting: a geff group can contain another complete geff group, whose
 * node ids are the values of a node property of the outer graph. This tutorial
 * writes the full-depth tracking structure of the specification: a core graph
 * of detections linked to a tracklet graph, itself linked to a lineage graph.
 */
public class Tutorial10Geffception
{

	/**
	 * A detection in a 2D time-lapse, with the tracklet it belongs to. The
	 * tracklet id is what links the core graph to the tracklet graph.
	 */
	record Cell( long id, double x, double y, int t, int trackletId )
	{}

	/**
	 * A tracklet node of the nested tracklet graph: its id IS the tracklet id
	 * of the core graph. It carries the lineage it belongs to, and a property
	 * of the tracklet itself. Your code could determine this automatically from
	 * the core graph, but here we hard-code it for clarity.
	 */
	record Tracklet( long trackletId, int lineageId, int nNodes )
	{}

	/**
	 * A lineage node of the nested lineage graph: its id IS the lineage id of
	 * the tracklet graph. It carries a property of the lineage itself. The
	 * same: your code could determine this automatically from the tracklet
	 * graph, but here we hard-code it for clarity.
	 */
	record Lineage( long lineageId, int nTracklets )
	{}

	/**
	 * A graph edge: source and target node ids.
	 */
	record Link( long source, long target )
	{
		public long[] link()
		{
			return new long[] { source, target };
		}
	}

	public static final void main( final String[] args ) throws IOException, GeffException
	{
		final Path path = Tutorial01MinimalGraph.tutorialDir.resolve( "geffception.zarr" );

		// Delete any previous run's output.
		FileUtils.deleteDirectory( path.toFile() );

		// ------------------------------------------------------------------------
		// Our data: 17 detections over 7 frames, shaped as a fork. The cell
		// of tracklet 1 divides at frame 4 in two daughter cells, the
		// tracklets 2 and 3; the tracklet 4 is a second track with no
		// divisions, running over the 7 frames. Two lineages: the fork
		// (tracklets 1, 2 and 3) and the lone track.
		// ------------------------------------------------------------------------
		final List< Cell > cells = List.of(
				// Tracklet 1: the parent cell, frames 0 to 3. Its last node
				// (frame 3) is the division: two outgoing edges, which is
				// what terminates a tracklet.
				new Cell( 0, 10.5, 20.5, 0, 1 ),
				new Cell( 1, 12.0, 20.0, 1, 1 ),
				new Cell( 2, 14.0, 21.0, 2, 1 ),
				new Cell( 3, 16.5, 20.5, 3, 1 ),
				// Tracklet 2: the first daughter, frames 4 to 6.
				new Cell( 4, 18.0, 22.0, 4, 2 ),
				new Cell( 5, 20.0, 23.0, 5, 2 ),
				new Cell( 6, 22.5, 22.5, 6, 2 ),
				// Tracklet 3: the second daughter, frames 4 to 6.
				new Cell( 7, 16.0, 19.0, 4, 3 ),
				new Cell( 8, 14.5, 18.0, 5, 3 ),
				new Cell( 9, 13.0, 17.5, 6, 3 ),
				// Tracklet 4: a second track with no divisions, frames 0 to 6.
				new Cell( 10, 40.0, 21.0, 0, 4 ),
				new Cell( 11, 41.0, 21.0, 1, 4 ),
				new Cell( 12, 42.0, 21.0, 2, 4 ),
				new Cell( 13, 43.0, 21.0, 3, 4 ),
				new Cell( 14, 44.0, 21.0, 4, 4 ),
				new Cell( 15, 45.0, 21.0, 5, 4 ),
				new Cell( 16, 46.0, 21.0, 6, 4 ) );

		// The edges of the core graph: the two tracks, plus the division,
		// where the parent's last node (node 3) has TWO outgoing edges,
		// one per daughter. The terminating node of a tracklet may have any
		// outgoing degree: this is how the specification defines tracklets.
		final List< Link > links = List.of(
				new Link( 0, 1 ), new Link( 1, 2 ), new Link( 2, 3 ),
				new Link( 3, 4 ), new Link( 3, 7 ),
				new Link( 4, 5 ), new Link( 5, 6 ),
				new Link( 7, 8 ), new Link( 8, 9 ),
				new Link( 10, 11 ), new Link( 11, 12 ), new Link( 12, 13 ),
				new Link( 13, 14 ), new Link( 14, 15 ), new Link( 15, 16 ) );

		// The tracklet graph: one node per tracklet, whose id IS the
		// tracklet id. Each carries the lineage it belongs to and a
		// property of the tracklet itself. Its edges mirror the divisions:
		// the parent tracklet connects to its daughters.
		final List< Tracklet > tracklets = List.of(
				new Tracklet( 1, 1, 4 ),
				new Tracklet( 2, 1, 3 ),
				new Tracklet( 3, 1, 3 ),
				new Tracklet( 4, 2, 7 ) );

		final List< Link > trackletLinks = List.of(
				new Link( 1, 2 ), new Link( 1, 3 ) );

		// The lineage graph: one node per lineage, whose id IS the lineage
		// id of the tracklet graph. No edges: a lineage is a weakly
		// connected component, not a path.
		final List< Lineage > lineages = List.of(
				new Lineage( 1, 3 ),
				new Lineage( 2, 1 ) );

		// ------------------------------------------------------------------------
		// Write the core graph: the detections and their edges.
		// ------------------------------------------------------------------------
		/*-
		 * Three geff groups are written in one container, each with its own
		 * writers and metadata, nested into one another. The layout is:
		 *
		 *   geffception.zarr/
		 *   └── core.geff/            ← the detections and their edges
		 *       ├── nodes/
		 *       ├── edges/
		 *       └── tracklet.geff/    ← one node per tracklet
		 *           ├── nodes/
		 *           ├── edges/
		 *           └── lineage.geff/ ← one node per lineage
		 *               ├── nodes/
		 *               └── edges/
		 *
		 * The geffGroup argument of the writer places the geff hierarchy
		 * under a group of the container; the metadata is written to the
		 * same group with writeToN5. The inner graphs are written with the
		 * same mechanism: a geff group is just a path.
		 */
		final GeffPropertyWriter< Cell > nodeWriter = new GeffPropertyWriter<>( cells, ElementType.NODE );
		nodeWriter.id( Cell::id )
				.add( "x", Cell::x )
				.add( "y", Cell::y )
				.add( "t", Cell::t )
				.add( "tracklet_id", Cell::trackletId );

		final GeffPropertyWriter< Link > edgeWriter = new GeffPropertyWriter<>( links, ElementType.EDGE );
		edgeWriter.id( Link::source, Link::target );

		final GeffMetadata coreMetadata = GeffMetadata.builder()
				.fillFrom( nodeWriter )
				.fillFrom( edgeWriter )
				.axes(
						GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER ),
						GeffAxis.createSpaceAxis( "y", GeffAxis.UNIT_MICROMETER ),
						GeffAxis.createTimeAxis( "t", GeffAxis.UNIT_FRAME ) )
				/*
				 * The track conventions of the specification: the
				 * track_node_props metadata declares which node property
				 * carries the tracklet membership. Every node of a tracklet
				 * shares its value, and all nodes of different tracklets
				 * differ.
				 */
				.trackNodeProps( Map.of( "tracklet", "tracklet_id" ) )
				/*
				 * And the geffception link: the related object points at the
				 * nested tracklet graph, and its node_prop is the property
				 * whose values are the node ids of that graph. The path is
				 * relative to the geff group: the nested graph lives INSIDE it,
				 * so no ../ here, unlike the sibling objects of step 9.
				 */
				.relatedObjects( new RelatedObjects().geff( "tracklet.geff", "tracklet_id" ) )
				.build();

		// ------------------------------------------------------------------------
		// Write the tracklet graph.
		// ------------------------------------------------------------------------
		final GeffPropertyWriter< Tracklet > trackletNodeWriter = new GeffPropertyWriter<>( tracklets, ElementType.NODE );
		trackletNodeWriter.id( Tracklet::trackletId )
				.add( "lineage_id", Tracklet::lineageId )
				.add( "n_nodes", Tracklet::nNodes );

		final GeffPropertyWriter< Link > trackletEdgeWriter = new GeffPropertyWriter<>( trackletLinks, ElementType.EDGE );
		trackletEdgeWriter.id( Link::source, Link::target );

		final GeffMetadata trackletMetadata = GeffMetadata.builder()
				.fillFrom( trackletNodeWriter )
				.fillFrom( trackletEdgeWriter )
				.trackNodeProps( Map.of( "lineage", "lineage_id" ) )
				.relatedObjects( new RelatedObjects().geff( "lineage.geff", "lineage_id" ) )
				.build();

		// ------------------------------------------------------------------------
		// Write the lineage graph.
		// ------------------------------------------------------------------------
		final GeffPropertyWriter< Lineage > lineageNodeWriter = new GeffPropertyWriter<>( lineages, ElementType.NODE );
		lineageNodeWriter.id( Lineage::lineageId )
				.add( "n_tracklets", Lineage::nTracklets );

		// No edges for the lineage graph: a lineage is a weakly connected
		// component, not a path. But every geff group must contain BOTH a
		// nodes group and an edges group (albeit empty), per the
		// specification: so the empty edge set is written all the same.
		final GeffPropertyWriter< Link > lineageEdgeWriter = new GeffPropertyWriter<>( List.of(), ElementType.EDGE );
		lineageEdgeWriter.id( Link::source, Link::target );

		final GeffMetadata lineageMetadata = GeffMetadata.builder()
				.fillFrom( lineageNodeWriter )
				.build();

		// Write everything: outer graph first, then the nested ones.
		try (N5Writer n5 = IoUtils.createZarrWriter( path.toString() ))
		{
			nodeWriter.write( n5, null, 0, "core.geff" );
			edgeWriter.write( n5, null, 0, "core.geff" );
			coreMetadata.writeToN5( n5, "core.geff" );
			trackletNodeWriter.write( n5, null, 0, "core.geff/tracklet.geff" );
			trackletEdgeWriter.write( n5, null, 0, "core.geff/tracklet.geff" );
			trackletMetadata.writeToN5( n5, "core.geff/tracklet.geff" );
			lineageNodeWriter.write( n5, null, 0, "core.geff/tracklet.geff/lineage.geff" );
			lineageEdgeWriter.write( n5, null, 0, "core.geff/tracklet.geff/lineage.geff" );
			lineageMetadata.writeToN5( n5, "core.geff/tracklet.geff/lineage.geff" );
		}

		// ------------------------------------------------------------------------
		// Read the graphs back, following the geffception chain.
		// ------------------------------------------------------------------------
		try (N5Reader n5 = IoUtils.openZarrReader( path.toString() ))
		{
			final GeffMetadata coreMetadataRead = GeffMetadata.readFromN5( n5, "core.geff" );
			System.out.println( "Tracking graph: core.geff (" + countNodes( n5, "core.geff", ElementType.NODE )
					+ " nodes, " + countNodes( n5, "core.geff", ElementType.EDGE ) + " edges)" );
			System.out.println( " - track_node_props: " + coreMetadataRead.getTrackNodeProps() );
			final RelatedObject coreRo = coreMetadataRead.getRelatedObjects().getGeffObjects().get( 0 );
			System.out.println( " - related object: geff, path: " + coreRo.getPath()
					+ ", node prop: " + coreRo.getNodeProp() );

			/*
			 * The nested graph is found at the path of the related object,
			 * resolved against the geff group with RelatedObject.resolve:
			 * from core.geff, the bare path "tracklet.geff" resolves to
			 * "core.geff/tracklet.geff" — directly usable by the readers.
			 */
			final GeffProperties nodeProps = PropertyReader.loadProperties( n5, ElementType.NODE, "core.geff" );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< DoubleType > xProp = ( GeffProperty< DoubleType > ) nodeProps.properties().get( "x" );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< DoubleType > yProp = ( GeffProperty< DoubleType > ) nodeProps.properties().get( "y" );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< UnsignedIntType > tProp = ( GeffProperty< UnsignedIntType > ) nodeProps.properties().get( "t" );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< UnsignedIntType > trackletIdProp = ( GeffProperty< UnsignedIntType > ) nodeProps.properties().get( "tracklet_id" );

			final String trackletGroup = coreRo.resolve( "core.geff" );
			final GeffMetadata trackletMetadataRead = GeffMetadata.readFromN5( n5, trackletGroup );
			final GeffProperties trackletProps = PropertyReader.loadProperties( n5, ElementType.NODE, trackletGroup );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< UnsignedIntType > lineageIdProp = ( GeffProperty< UnsignedIntType > ) trackletProps.properties().get( "lineage_id" );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< UnsignedIntType > nNodesProp = ( GeffProperty< UnsignedIntType > ) trackletProps.properties().get( "n_nodes" );

			// Join: tracklet id -> its lineage and size.
			final Map< Long, Long > trackletToLineage = new HashMap<>();
			final Map< Long, Integer > trackletSize = new HashMap<>();
			for ( int i = 0; i < trackletProps.numElements(); i++ )
			{
				trackletProps.elementIndex().set( i );
				final long id = trackletProps.id().getAt().getIntegerLong();
				trackletToLineage.put( id, lineageIdProp.getAt().getIntegerLong() );
				trackletSize.put( id, ( int ) nNodesProp.getAt().getIntegerLong() );
			}

			final RelatedObject trackletRo = trackletMetadataRead.getRelatedObjects().getGeffObjects().get( 0 );
			final String lineageGroup = trackletRo.resolve( trackletGroup );
			final GeffMetadata lineageMetadataRead = GeffMetadata.readFromN5( n5, lineageGroup );
			final GeffProperties lineageProps = PropertyReader.loadProperties( n5, ElementType.NODE, lineageGroup );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< UnsignedIntType > nTrackletsProp = ( GeffProperty< UnsignedIntType > ) lineageProps.properties().get( "n_tracklets" );

			// Join: lineage id -> its tracklet count.
			final Map< Long, Integer > lineageSize = new HashMap<>();
			for ( int i = 0; i < lineageProps.numElements(); i++ )
			{
				lineageProps.elementIndex().set( i );
				lineageSize.put( lineageProps.id().getAt().getIntegerLong(),
						( int ) nTrackletsProp.getAt().getIntegerLong() );
			}

			System.out.println( "\nIterating over the detections, following the chain node -> tracklet -> lineage:" );
			for ( int i = 0; i < nodeProps.numElements(); i++ )
			{
				nodeProps.elementIndex().set( i );
				final long trackletId = trackletIdProp.getAt().getIntegerLong();
				final long lineageId = trackletToLineage.get( trackletId );
				System.out.println( " - cell " + nodeProps.id().getAt().getIntegerLong()
						+ " (frame " + tProp.getAt().getIntegerLong()
						+ ", x=" + xProp.getAt().get() + ", y=" + yProp.getAt().get()
						+ "): tracklet " + trackletId + " -> lineage " + lineageId
						+ " (" + lineageSize.get( lineageId ) + " tracklets)" );
			}

			System.out.println( "\nTracklet graph: " + trackletGroup + " ("
					+ countNodes( n5, trackletGroup, ElementType.NODE ) + " nodes, "
					+ countNodes( n5, trackletGroup, ElementType.EDGE ) + " edges)" );
			System.out.println( " - track_node_props: " + trackletMetadataRead.getTrackNodeProps() );
			for ( int i = 0; i < trackletProps.numElements(); i++ )
			{
				trackletProps.elementIndex().set( i );
				System.out.println( " - tracklet " + trackletProps.id().getAt().getIntegerLong()
						+ ": lineage " + lineageIdProp.getAt().getIntegerLong()
						+ ", " + nNodesProp.getAt().getIntegerLong() + " nodes" );
			}

			System.out.println( "\nLineage graph: " + lineageGroup + " ("
					+ countNodes( n5, lineageGroup, ElementType.NODE ) + " nodes, "
					+ countNodes( n5, lineageGroup, ElementType.EDGE ) + " edges)" );
			// The chain ends here: the lineage graph declares no related
			// objects of its own (getRelatedObjects returns null when there
			// are none), so there is no further geffception link to follow.
			System.out.println( " - related objects: " + ( lineageMetadataRead.getRelatedObjects() == null
					? "none, the geffception chain ends here"
					: lineageMetadataRead.getRelatedObjects() ) );
			for ( int i = 0; i < lineageProps.numElements(); i++ )
			{
				lineageProps.elementIndex().set( i );
				System.out.println( " - lineage " + lineageProps.id().getAt().getIntegerLong()
						+ ": " + nTrackletsProp.getAt().getIntegerLong() + " tracklets" );
			}
		}
	}

	/**
	 * Count the elements of an element type in a geff group.
	 */
	private static int countNodes( final N5Reader n5, final String geffGroup, final ElementType type )
			throws IOException, GeffException
	{
		final GeffProperties props = PropertyReader.loadProperties( n5, type, geffGroup );
		return ( int ) props.numElements();
	}
}
