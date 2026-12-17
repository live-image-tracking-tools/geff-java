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

import static org.litt.geff.bind.Construction.buildElements;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.function.Supplier;

import org.janelia.saalfeldlab.n5.N5Reader;
import org.litt.geff.bind.Construction.FromId;
import org.litt.geff.bind.Construction.FromProperty;
import org.litt.geff.bind.Construction.NodeConstructor;
import org.litt.geff.bind.ElementCreator;
import org.litt.geff.io.IoUtils;
import org.litt.geff.io.PropertyReader;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.Maybe.MaybeDouble;
import org.litt.geff.props.Suppliers;

/**
 * Tutorial step 14: the bind framework.
 * <p>
 * Steps 11 to 13 read properties, but the client code still iterates elements
 * and feeds values by hand. The bind framework does it for you: you describe
 * your element type with a <em>builder</em>, an object with one method
 * annotated with {@code @NodeConstructor} (or {@code @EdgeConstructor}), whose
 * parameters are annotated with {@code @FromId} and {@code @FromProperty}.
 * Binding the builder to a {@code GeffProperties} collection yields an element
 * factory that invokes the method once per element, feeding each parameter from
 * the matching property, with automatic type conversion where needed.
 * <p>
 * We read the spheres of step 4, the fork of step 10, and the labels of step
 * 12.
 */
public class Tutorial14BindFramework
{

	public static class CellBuilder
	{
		record Cell( long id, double x, double y, double z, double radius )
		{}

		final List< Cell > cells = new ArrayList<>();

		@NodeConstructor
		public void addNode(
				@FromId final long id,
				@FromProperty( "x" ) final double x,
				@FromProperty( "y" ) final double y,
				@FromProperty( "z" ) final double z,
				@FromProperty( "radius" ) final MaybeDouble radius )
		{
			System.out.println( id + ": x = " + x + ", y = " + y + ", z = " + z + ", radius = "
					+ ( radius.isPresent() ? radius.get() : "MISSING" ) );
			// buildElements returns nothing: the builder is the collector.
			// We accumulate the built cell, and retrieve the list below.
			final double r = radius.isPresent() ? radius.get() : Double.NaN;
			cells.add( new Cell( id, x, y, z, r ) );
		}
	}

	public static class TimestepBuilder
	{
		record Cell( long id, int t, long trackletId )
		{}

		final List< Cell > cells = new ArrayList<>();

		@NodeConstructor
		public void addNode(
				@FromId final long id,
				@FromProperty( "t" ) final int t,
				@FromProperty( "tracklet_id" ) final long trackletId )
		{
			cells.add( new Cell( id, t, trackletId ) );
		}
	}

	public static class LabelBuilder
	{
		final List< String > labels = new ArrayList<>();

		@NodeConstructor
		public void addNode(
				@FromId final long id,
				@FromProperty( "label" ) final String label )
		{
			labels.add( label );
		}
	}

	public static class MixedBuilder
	{
		private final Supplier< OptionalDouble > radiusSupplier;

		MixedBuilder( final GeffProperties nodeProps )
		{
			// A manual supplier for the radius, built once, from the SHARED
			// element index of the collection.
			radiusSupplier = Suppliers.asOptionalDoubleSupplier( nodeProps.property( "radius" ) );
		}

		@NodeConstructor
		public void addNode(
				@FromId final long id,
				@FromProperty( "x" ) final double x )
		{
			System.out.println( id + ": x = " + x + ", manual radius = " + radiusSupplier.get() );
		}
	}

	public static class BadBuilder
	{
		@NodeConstructor
		public void addNode( @FromProperty( "height" ) final double height )
		{}
	}

	public static final void main( final String[] args ) throws Throwable
	{
		// ------------------------------------------------------------------------
		// The simple case.
		// ------------------------------------------------------------------------
		/*
		 * The spheres of step 4, loaded as in step 13. The builder above
		 * declares one method per element: id, x, y, z, and the optional radius
		 * as a MaybeDouble. Note that the builder classes are PUBLIC: the
		 * framework binds them with method handles, which cannot reach into
		 * package-private classes.
		 */
		final Path spheresPath = Tutorial01MinimalGraph.tutorialDir.resolve( "spheres-missing.zarr" );
		try (N5Reader n5 = IoUtils.openZarrReader( spheresPath.toString() ))
		{
			final GeffProperties nodeProps = PropertyReader.loadProperties( n5, ElementType.NODE );
			final CellBuilder builder = new CellBuilder();
			System.out.println( "\nbuildElements:" );
			buildElements( builder, nodeProps );
			// prints:
			// buildElements:
			// 0: x = 1.0, y = 2.0, z = 3.0, radius = 0.5
			// 1: x = 4.0, y = 5.0, z = 6.0, radius = MISSING
			// 2: x = 7.0, y = 8.0, z = 9.0, radius = 0.7
			//
			// The optional radius could also be declared as OptionalDouble,
			// with the same behavior.
			//
			// buildElements returns nothing: the builder is the collector.
			// It is free to accumulate the elements however it wants, so the
			// framework cannot guess what to return. We retrieve what the
			// builder built:
			System.out.println( "built " + builder.cells.size() + " cells; first: " + builder.cells.get( 0 ) );
			// prints:
			// built 3 cells; first: Cell[id=0, x=1.0, y=2.0, z=3.0, radius=0.5]
			//
			// (The missing radius was stored as NaN in this example. A real
			// application would keep the MaybeDouble, or use OptionalDouble.)

			// ------------------------------------------------------------------------
			// Mixing bound and manual parameters.
			// ------------------------------------------------------------------------
			/*
			 * You can mix and match: the MixedBuilder takes a plain supplier
			 * built by hand (step 12) in its constructor, and annotated
			 * parameters for the rest. The manual supplier closes over the
			 * SHARED element index of the collection, which the framework
			 * advances for every element, so it reads the right element.
			 */
			System.out.println( "\nmixing bound and manual parameters:" );
			buildElements( new MixedBuilder( nodeProps ), nodeProps );
			// prints:
			// mixing bound and manual parameters:
			// 0: x = 1.0, manual radius = OptionalDouble[0.5]
			// 1: x = 4.0, manual radius = OptionalDouble.empty
			// 2: x = 7.0, manual radius = OptionalDouble[0.7]

			// ------------------------------------------------------------------------
			// Driving the loop yourself: ElementCreator.
			// ------------------------------------------------------------------------
			/*
			 * buildElements is a convenience: it binds the builder and loops
			 * over all elements. The binding itself is available as an
			 * ElementCreator, with a createElement( i ) method that sets the
			 * element index and invokes the constructor method. This lets you
			 * drive the iteration: skip elements, interleave your own code,
			 * etc.
			 */
			final ElementCreator creator = ElementCreator.of( new CellBuilder(), nodeProps );
			int created = 0;
			System.out.println( "\ndriving the loop ourselves, only cells with a radius:" );
			for ( int i = 0; i < nodeProps.numElements(); ++i )
			{
				nodeProps.elementIndex().set( i );
				if ( nodeProps.property( "radius" ).isMissing() )
					continue; // skip this element
				creator.createElement( i );
				created++;
			}
			System.out.println( "created " + created + " cells." );
			// prints:
			// driving the loop ourselves, only cells with a radius:
			// 0: x = 1.0, y = 2.0, z = 3.0, radius = 0.5
			// 2: x = 7.0, y = 8.0, z = 9.0, radius = 0.7
			// created 2 cells.
		}

		// ------------------------------------------------------------------------
		// Automatic type conversion.
		// ------------------------------------------------------------------------
		/*
		 * The fork of step 10 declares t and tracklet_id as uint32 on disk, and
		 * the id as uint64. The builder declares them as int, long and long:
		 * the framework sees the mismatch and converts automatically. And since
		 * the builder accumulates into a list, this is real construction: an
		 * object graph built from a geff file.
		 */
		final Path geffceptionPath = Tutorial01MinimalGraph.tutorialDir.resolve( "geffception.zarr" );
		try (N5Reader n5 = IoUtils.openZarrReader( geffceptionPath.toString() ))
		{
			final GeffProperties coreProps = PropertyReader.loadProperties( n5, ElementType.NODE, "core.geff" );
			final TimestepBuilder builder = new TimestepBuilder();
			buildElements( builder, coreProps );
			System.out.println( "\nbuilt " + builder.cells.size() + " cells; first: " + builder.cells.get( 0 )
					+ ", last: " + builder.cells.get( builder.cells.size() - 1 ) );
			// prints:
			// built 17 cells; first: Cell[id=0, t=0, trackletId=1], last:
			// Cell[id=16, t=6, trackletId=4]
		}

		// ------------------------------------------------------------------------
		// Strings.
		// ------------------------------------------------------------------------
		/*
		 * The labels of step 12 are string properties (the spec-compliant
		 * Zarr "string" datasets). Declaring the parameter as String makes
		 * the framework bind through the string supplier, exactly like the
		 * asMaybeStringSupplier flavor of step 12.
		 */
		final Path labelsPath = Tutorial01MinimalGraph.tutorialDir.resolve( "labels.zarr" );
		try (N5Reader n5 = IoUtils.openZarrReader( labelsPath.toString() ))
		{
			final GeffProperties labelProps = PropertyReader.loadProperties( n5, ElementType.NODE );
			final LabelBuilder builder = new LabelBuilder();
			buildElements( builder, labelProps );
			System.out.println( "\nlabels: " + builder.labels );
			// prints:
			// labels: [apical, basal, side]
		}

		// ------------------------------------------------------------------------
		// Binding errors.
		// ------------------------------------------------------------------------
		/*
		 * Binding happens when the builder is bound to the collection (that is,
		 * when buildElements or ElementCreator.of is called), not when elements
		 * are created. A builder asking for a property the store does not have
		 * fails right away, with a clear message. (Today the error surfaces as
		 * a NoSuchElementException; it may be wrapped in a GeffBindError in a
		 * future version.)
		 */
		final Path spheresPath2 = Tutorial01MinimalGraph.tutorialDir.resolve( "spheres-missing.zarr" );
		try (N5Reader n5 = IoUtils.openZarrReader( spheresPath2.toString() ))
		{
			final GeffProperties nodeProps = PropertyReader.loadProperties( n5, ElementType.NODE );
			try
			{
				buildElements( new BadBuilder(), nodeProps );
			}
			catch ( final Throwable e )
			{
				System.out.println( "\nbinding error: " + e.getClass().getSimpleName() + ": " + e.getMessage() );
			}
			// prints:
			// binding error: NoSuchElementException: No property "height" found
		}
	}
}
