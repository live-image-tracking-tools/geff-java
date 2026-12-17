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
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

import org.janelia.saalfeldlab.n5.N5Reader;
import org.litt.geff.GeffException;
import org.litt.geff.GeffMetadata;
import org.litt.geff.RelatedObject;
import org.litt.geff.io.IoUtils;
import org.litt.geff.io.PropertyReader;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.GeffProperty;
import org.litt.geff.props.Suppliers;

import net.imglib2.type.numeric.real.DoubleType;

/**
 * Tutorial step 13: loading ALL the properties of an element type at once, the
 * {@code GeffProperties} collection.
 * <p>
 * Steps 11 and 12 loaded properties manually, naming the Zarr arrays. This is
 * the honest way to see what a property IS, but not how a reader works. A true
 * reader of GEFF files opens the store as a whole and loads all the properties
 * of an element type in ONE call: the ids included, the paths derived from the
 * property metadata the writer recorded, and the element index shared across
 * everything. The result is a {@link GeffProperties GeffProperties} collection:
 * the counterpart of the writer of the earlier steps.
 * <p>
 * We read the spheres of step 4, which carry x, y, z and an OPTIONAL radius,
 * then a nested geff group (step 10), and finally we see how to inject
 * hand-loaded properties into a collection.
 */
public class Tutorial13LoadingProperties
{

	public static final void main( final String[] args ) throws IOException, GeffException
	{
		// ------------------------------------------------------------------------
		// Loading all the node properties at once.
		// ------------------------------------------------------------------------
		final Path spheresPath = Tutorial01MinimalGraph.tutorialDir.resolve( "spheres-missing.zarr" );
		try (N5Reader n5 = IoUtils.openZarrReader( spheresPath.toString() ))
		{
			/*
			 * One call. No array paths: loadProperties reads the property
			 * metadata from the geff group of the store, determines for each
			 * property whether it is optional and/or var-length, derives the
			 * canonical Zarr array paths, and loads one GeffProperty per
			 * property — the "id" property included.
			 */
			final GeffProperties nodeProps = PropertyReader.loadProperties( n5, ElementType.NODE );
			System.out.println( "\nnodeProps = " + nodeProps );
			// prints:
			// nodeProps = GeffProperties{
			// elementType=NODE,
			// numElements=3,
			// elementIndex=0,
			// id=GeffProperty<UnsignedLongType>{identifier="id", scalar},
			// properties={
			// x=GeffProperty<DoubleType>{identifier="x", scalar}
			// y=GeffProperty<DoubleType>{identifier="y", scalar}
			// z=GeffProperty<DoubleType>{identifier="z", scalar}
			// radius=GeffProperty<DoubleType>{identifier="radius", scalar,
			// optional}}
			// }
			//
			//
			// The collection mirrors what the GeffPropertyWriter built in the
			// earlier steps: an id, the properties by identifier, the number
			// of elements, and one element index shared by everything.

			// ------------------------------------------------------------------------
			// Retrieving properties by identifier.
			// ------------------------------------------------------------------------
			final GeffProperty< DoubleType > x = nodeProps.property( "x" );
			final GeffProperty< DoubleType > radius = nodeProps.property( "radius" );
			System.out.println( "\nnodeProps.property(\"x\") = " + x );
			System.out.println( "nodeProps.property(\"radius\") = " + radius );
			// prints:
			// nodeProps.property("x") =
			// GeffProperty<DoubleType>{identifier="x", scalar}
			// nodeProps.property("radius") =
			// GeffProperty<DoubleType>{identifier="radius", scalar, optional}
			//
			// The optional flag was derived from the presence of the
			// "missing" array on disk. Everything we learned in steps 11 and
			// 12 applies to these properties: cursors, getAt(), suppliers,
			// converters, decorators.

			// ------------------------------------------------------------------------
			// The shared element index: everything moves in lock-step.
			// ------------------------------------------------------------------------
			/*
			 * All the properties of the collection share ONE ElementIndex.
			 * Setting it on the collection — or on any single property, which
			 * is the same object — positions EVERY property on the same
			 * element. This is what makes multi-property iteration painless.
			 */
			nodeProps.elementIndex().set( 1 );
			System.out.println( "\nafter nodeProps.elementIndex().set( 1 ):" );
			System.out.println( "  x.elementIndex() = " + x.elementIndex().get() );
			System.out.println( "  radius.elementIndex() = " + radius.elementIndex().get() );
			// prints:
			// after nodeProps.elementIndex().set( 1 ):
			// x.elementIndex() = 1
			// radius.elementIndex() = 1

			// ------------------------------------------------------------------------
			// Iterating all the elements, all the properties.
			// ------------------------------------------------------------------------
			/*
			 * The payoff: with the shared element index and the suppliers of
			 * step 12, iterating a graph's properties is a plain loop. The
			 * optional radius goes through its OptionalDouble supplier, so the
			 * missing element cannot be mistaken for a value (the warning of
			 * step 11).
			 */
			final DoubleSupplier sx = Suppliers.asDoubleSupplier( x );
			final Supplier< java.util.OptionalDouble > sradius = Suppliers.asOptionalDoubleSupplier( radius );
			final GeffProperty< DoubleType > y = nodeProps.property( "y" );
			final GeffProperty< DoubleType > z = nodeProps.property( "z" );
			final DoubleSupplier sy = Suppliers.asDoubleSupplier( y );
			final DoubleSupplier sz = Suppliers.asDoubleSupplier( z );
			System.out.println( "\nall elements, all properties:" );
			for ( int i = 0; i < nodeProps.numElements(); ++i )
			{
				nodeProps.elementIndex().set( i );
				System.out.println( i + ": x = " + sx.getAsDouble()
						+ ", y = " + sy.getAsDouble()
						+ ", z = " + sz.getAsDouble()
						+ ", radius = " + ( sradius.get().isPresent() ? sradius.get().getAsDouble() : "MISSING" ) );
			}
			// prints:
			// all elements, all properties:
			// 0: x = 1.0, y = 2.0, z = 3.0, radius = 0.5
			// 1: x = 4.0, y = 5.0, z = 6.0, radius = MISSING
			// 2: x = 7.0, y = 8.0, z = 9.0, radius = 0.7

			// ------------------------------------------------------------------------
			// The put() escape hatch.
			// ------------------------------------------------------------------------
			/*
			 * Sometimes you have a GeffProperty that did NOT come from the
			 * reader: loaded manually from a non-standard location (e.g. an old
			 * geff file whose property metadata is missing), or built in memory
			 * by hand. put() inserts it into the collection, after which it is
			 * indistinguishable from the loaded ones.
			 *
			 * NOTE the element index given to loadProperty: the SHARED one of
			 * the collection. The injected property then moves in lock-step
			 * with everything else. This is precisely what makes it usable by
			 * the suppliers and the bind framework of step 14.
			 */
			final GeffProperty< ? > x2 = PropertyReader.loadProperty( n5, "x2", nodeProps.elementIndex(),
					"nodes/props/x/values", null, null );
			nodeProps.put( x2 );
			System.out.println( "\nnodeProps.properties() = " + nodeProps.properties().keySet() );
			System.out.println( "nodeProps.property(\"x2\") = " + nodeProps.property( "x2" ) );
			// prints:
			// nodeProps.properties() = [x, y, z, radius, x2]
			// nodeProps.property("x2") =
			// GeffProperty<DoubleType>{identifier="x2", scalar}
			//
			// This is how the reader supports geff files that predate
			// property metadata, or exotic layouts: the caller names the
			// arrays, the collection does the rest.
		}

		// ------------------------------------------------------------------------
		// Nested geff groups: the geffGroup flavor, driven by the related objects.
		// ------------------------------------------------------------------------
		/*
		 * The geffception store of step 10 keeps its graphs in NESTED
		 * groups: core.geff, then tracklet.geff inside it, then
		 * lineage.geff inside that. The container root is NOT itself a
		 * geff: loadProperties takes the geff group as an argument,
		 * relative to the container root, to point the reader at the graph
		 * to load.
		 *
		 * But how does a true reader know WHICH group to open? For the
		 * primary graph, by convention (or the caller decides). For the
		 * nested ones, the store tells it: each geff group's metadata
		 * carries related objects of type "geff" (step 9), whose path
		 * points at the nested graph. resolve() turns that relative path
		 * into the group path loadProperties expects. So we never guess:
		 * we load a graph, ask its metadata where its nested graphs are,
		 * and descend.
		 */
		final Path geffceptionPath = Tutorial01MinimalGraph.tutorialDir.resolve( "geffception.zarr" );
		try (N5Reader n5 = IoUtils.openZarrReader( geffceptionPath.toString() ))
		{
			// The primary graph: the cell graph of the fork (step 10).
			final GeffProperties coreProps = PropertyReader.loadProperties( n5, ElementType.NODE, "core.geff" );
			System.out.println( "\ncore.geff: numElements = " + coreProps.numElements()
					+ ", properties = " + coreProps.properties().keySet() );
			// prints:
			// core.geff: numElements = 17, properties = [x, y, t, tracklet_id]

			// The store tells us where the tracklet graph lives: the geff
			// related object of the core metadata, resolved against the
			// group we are in.
			final GeffMetadata coreMeta = GeffMetadata.readFromN5( n5, "core.geff" );
			final RelatedObject trackletRo = coreMeta.getRelatedObjects().getGeffObjects().get( 0 );
			final String trackletGroup = trackletRo.resolve( "core.geff" );
			System.out.println( "tracklet graph at: " + trackletGroup );
			// prints:
			// tracklet graph at: core.geff/tracklet.geff

			final GeffProperties trackletProps = PropertyReader.loadProperties( n5, ElementType.NODE, trackletGroup );
			System.out.println( "tracklet.geff: numElements = " + trackletProps.numElements()
					+ ", properties = " + trackletProps.properties().keySet() );
			// prints:
			// tracklet.geff: numElements = 4, properties = [lineage_id, n_nodes]

			// And once more, down to the lineage graph.
			final GeffMetadata trackletMeta = GeffMetadata.readFromN5( n5, trackletGroup );
			final RelatedObject lineageRo = trackletMeta.getRelatedObjects().getGeffObjects().get( 0 );
			final String lineageGroup = lineageRo.resolve( trackletGroup );
			System.out.println( "lineage graph at: " + lineageGroup );
			final GeffProperties lineageProps = PropertyReader.loadProperties( n5, ElementType.NODE, lineageGroup );
			System.out.println( "lineage.geff: numElements = " + lineageProps.numElements()
					+ ", properties = " + lineageProps.properties().keySet() );
			// prints:
			// lineage graph at: core.geff/tracklet.geff/lineage.geff
			// lineage.geff: numElements = 2, properties = [n_tracklets]
		}
	}
}
