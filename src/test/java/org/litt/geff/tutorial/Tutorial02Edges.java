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
import org.litt.geff.props.Suppliers;

import net.imglib2.type.numeric.real.DoubleType;

/**
 * Tutorial step 2: the minimal graph of step 1, plus edges.
 * <p>
 * A graph has nodes <em>and</em> edges. Edges are written with a second
 * {@link GeffPropertyWriter}, whose element type is {@link ElementType#EDGE}.
 * The id of an edge is not a single number: it is the pair
 * {@code [source, target]} of node ids, so the edge id accessor returns an
 * array of 2 values, and the id is registered with a length of 2.
 */
public class Tutorial02Edges
{

	/** The client's data model: a point with an id and 2 coordinates. */
	record Point( long id, double x, double y )
	{}

	/** A graph edge: source and target node ids, plus a weight. */
	record Edge( long source, long target, double weight )
	{
		public long[] link()
		{
			return new long[] { source, target };
		}

	}

	public static final void main( final String[] args ) throws IOException, GeffException
	{
		final Path path = Tutorial01MinimalGraph.tutorialDir.resolve( "edges.zarr" );

		// Delete any previous run's output.
		FileUtils.deleteDirectory( path.toFile() );

		// ------------------------------------------------------------------------
		// Our data: the 3 points of step 1, and 2 edges between them.
		// ------------------------------------------------------------------------
		final List< Point > points = List.of(
				new Point( 0, 1., 2. ),
				new Point( 1, 4., 5. ),
				new Point( 2, 7., 8. ) );

		// The edges are identified by the source and target node ids, not from
		// the order in the point list!
		final List< Edge > edges = List.of(
				new Edge( 0, 1, 1.5 ), // edge from node 0 to node 1, weight 1.5
				new Edge( 1, 2, 2.5 ) );

		// ------------------------------------------------------------------------
		// Write the nodes.
		// ------------------------------------------------------------------------
		final GeffPropertyWriter< Point > nodeWriter = new GeffPropertyWriter<>( points, ElementType.NODE );
		nodeWriter.id( Point::id ) // mandatory: the node ids
				.add( "x", Point::x ) // scalar property
				.add( "y", Point::y ); // scalar property

		// ------------------------------------------------------------------------
		// Write the edges.
		// ------------------------------------------------------------------------
		/*
		 * Edges get their own writer, with the EDGE element type. The id of
		 * an edge is the pair [source, target]: it is registered from the two
		 * accessors, and the order of the arguments states the order of the
		 * columns — the convention of the GEFF specification, which matters
		 * for a directed graph. The length of the id vector is implicitly 2.
		 */
		final GeffPropertyWriter< Edge > edgeWriter = new GeffPropertyWriter<>( edges, ElementType.EDGE );
		edgeWriter.id( Edge::source, Edge::target ) // [source, target] pair
				.add( "weight", Edge::weight ); // a scalar property on edges

		// ------------------------------------------------------------------------
		// One metadata for the whole graph.
		// ------------------------------------------------------------------------
		/*
		 * Each writer knows the manifest of the properties it writes. The
		 * graph-level metadata is one object holding BOTH manifests, so we
		 * compose the two writers onto a single builder with fillFrom():
		 * each call fills the manifest matching the writer's element type and
		 * leaves the graph-level settings (geff version, directedness, axes)
		 * untouched.
		 *
		 * The builder defaults to the current GEFF version and to a DIRECTED
		 * graph, which is what our example is; use .directed( false ) to
		 * amend it for an undirected graph.
		 */
		final GeffMetadata metadata = GeffMetadata.builder()
				.fillFrom( nodeWriter )
				.fillFrom( edgeWriter )
				.build();

		/*
		 * Write everything over the same container: the node and edge
		 * datasets first, then the metadata. The metadata is what a reader
		 * uses to discover the properties, so it must be written before any
		 * reader opens the container (readers cache the attributes at open
		 * time).
		 */
		try (N5Writer n5 = IoUtils.createZarrWriter( path.toString() ))
		{
			nodeWriter.write( n5 ); // Write the node property datasets.
			edgeWriter.write( n5 ); // Write the edge property datasets.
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

			// Node and edge properties are discovered separately, from the
			// metadata manifests.
			final GeffProperties nodeProps = PropertyReader.loadProperties( n5, ElementType.NODE );
			final GeffProperties edgeProps = PropertyReader.loadProperties( n5, ElementType.EDGE );
			System.out.println( "Node properties (id excluded): " + nodeProps.properties().keySet() );
			System.out.println( "Edge properties (id excluded): " + edgeProps.properties().keySet() );

			// Iterating over the edges: the element index is common to the
			// edge id property and all edge properties.
			@SuppressWarnings( "unchecked" )
			final GeffProperty< DoubleType > weight = ( GeffProperty< DoubleType > ) edgeProps.properties().get( "weight" );
			// The edge id is a fixed-length property with 2 values per edge:
			// [source, target].
			final Supplier< long[] > edgeId = Suppliers.asLongArraySupplier( edgeProps.id() );
			System.out.println( "\nIterating over the edges:" );
			for ( int i = 0; i < edgeProps.numElements(); i++ )
			{
				edgeProps.elementIndex().set( i );
				final long[] ids = edgeId.get();
				System.out.println( " - edge " + ids[ 0 ] + " -> " + ids[ 1 ] + ": weight=" + weight.getAt().get() );
			}
		}
	}
}
