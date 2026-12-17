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

import java.nio.file.Path;

import org.janelia.saalfeldlab.n5.N5Reader;
import org.litt.geff.io.IoUtils;
import org.litt.geff.io.PropertyReader;
import org.litt.geff.props.ElementIndex;
import org.litt.geff.props.GeffProperty;

import net.imglib2.Cursor;
import net.imglib2.RandomAccess;
import net.imglib2.type.numeric.real.DoubleType;
import net.imglib2.type.numeric.real.FloatType;

/**
 * Tutorial step 11: reading properties, and the {@code GeffProperty}
 * abstraction.
 * <p>
 * The writing tutorials (steps 1 to 10) stopped at what lands on disk. This
 * step begins the reading side, and the central abstraction is the
 * {@link GeffProperty GeffProperty&lt;T&gt;} interface: it maps ONE node or
 * edge property into an imglib2-like container in memory. The container is
 * lazy: the Zarr arrays of the property ("values", "missing", "data") are
 * opened through n5-imglib2 as {@code RandomAccessibleInterval}s, and chunks
 * are read and cached only when they are needed. The intervals are typed, with
 * T the imglib2 {@code Type<T>} corresponding to the Zarr dtype.
 * <p>
 * We use the minimal graph of step 1 but from the reading side this time.
 */
public class Tutorial11ReadingProperties
{

	public static final void main( final String[] args )
	{
		final Path path = Tutorial01MinimalGraph.tutorialDir.resolve( "minimal.zarr" );

		// ------------------------------------------------------------------------
		// Loading a single property, manually.
		// ------------------------------------------------------------------------
		/*
		 * What follows is not how you typically would open a property, and
		 * doing it by hand here is deliberate. A true reader of GEFF files
		 * never names array paths itself: it opens the GEFF store as a
		 * whole, and loads ALL the properties of an element type in one
		 * call — the ids included — from the property metadata that the
		 * writer recorded. It then hands out the properties by identifier,
		 * with the element index shared across all of them. We will visit
		 * this idiom, GeffProperties.loadProperties, in step 13.
		 *
		 * Loading manually is still worth doing once: it shows what a
		 * property IS — up to three Zarr arrays, and nothing more — and
		 * that the whole machinery of the true reader is built on top of
		 * this humble call. Note also that the paths must resolve within
		 * the store we opened, which is why we hardcode them here; the
		 * true reader derives them from the store itself.
		 *
		 * The "values" array holds the property values: one value per node for
		 * a scalar property, and the first (and only) dimension of the array is
		 * the element dimension. The "missing" array (absent here) flags the
		 * nodes for which the property is missing, and the "data" array (absent
		 * here either) holds the payload of var-length properties. We give
		 * their paths to loadProperty, with the paths of the other two set to
		 * null since this property has neither.
		 */
		try (N5Reader n5 = IoUtils.openZarrReader( path.toString() ))
		{
			final String identifier = "x";
			// the Zarr array for "values"
			final String valuesPath = "nodes/props/x/values";
			// no "missing" array: the property is not optional
			final String missingPath = null;
			// no "data" array: the property is fixed-length
			final String dataPath = null;

			final GeffProperty< ? > property = PropertyReader.loadProperty( n5, identifier, new ElementIndex(), valuesPath, missingPath, dataPath );
			System.out.println( "property = " + property );
			// prints:
			// property = GeffProperty<DoubleType>{identifier="x", scalar}
			//
			// So this particular property is scalar DoubleType: one double
			// value for every node.

			// Before we go on: we know that the property generic type in this
			// case is DoubleType, so let's cast to avoid further casting
			// below...
			@SuppressWarnings( "unchecked" )
			final GeffProperty< DoubleType > x = ( GeffProperty< DoubleType > ) property;

			// ------------------------------------------------------------------------
			// General information about the GeffProperty.
			// ------------------------------------------------------------------------
			System.out.println( "x.identifier() = " + x.identifier() );
			System.out.println( "x.type() = " + x.type().getClass().getSimpleName() );
			System.out.println( "x.isOptional() = " + x.isOptional() );
			System.out.println( "x.isVarlength() = " + x.isVarlength() );
			// prints:
			// x.identifier() = x
			// x.type() = DoubleType
			// x.isOptional() = false
			// x.isVarlength() = false
			// These should be self-explanatory...

			// The following more interesting:
			System.out.println( "x.numElements() = " + x.numElements() );
			System.out.println( "x.numDimensions() = " + x.numDimensions() );
			// prints:
			// x.numElements() = 3
			// x.numDimensions() = 0
			// The "values" array for this property has shape [3], where the
			// first (and only) dimension is the element dimension: 3 elements
			// (nodes), and each row corresponds to the property value(s) of
			// one node.
			//
			// numDimensions() refers to the dimensionality of the property
			// PER ELEMENT: 0 for scalar properties, 1 for vector properties,
			// 2 for matrix properties, and so on. (We will meet vector and
			// var-length properties in step 12.)

			// ------------------------------------------------------------------------
			// Iterating over the elements.
			// ------------------------------------------------------------------------
			/*
			 * The values() method exposes the property values FOR THE CURRENT
			 * ELEMENT as a RandomAccessibleInterval<T>. This is basically a
			 * slice into the "values" array. The current element is set with
			 * elementIndex().set(i), and the content (and possibly shape) of
			 * values() changes accordingly.
			 *
			 * A RandomAccess obtained from the slice can be reused across
			 * elements: it holds the element index BY REFERENCE, so it stays
			 * live when elementIndex() moves. (A copy of the RandomAccess
			 * shares the element index as well, and therefore cannot be
			 * positioned independently on another element.)
			 */
			System.out.println( "\nIterating with RandomAccess" );
			final RandomAccess< DoubleType > ra = x.values().randomAccess();
			for ( int i = 0; i < x.numElements(); ++i )
			{
				x.elementIndex().set( i ); // Update the ra position
				final DoubleType value = ra.get();
				System.out.println( i + ": value = " + value.get() );
			}
			// prints:
			// 0: value = 1.0
			// 1: value = 4.0
			// 2: value = 7.0

			// The slice is also iterable with an ImgLib2 cursor, as any
			// other interval. For a SCALAR property, the slice is a
			// 0-dimensional interval with a single value; the cursor yields
			// exactly that value for the current element.
			System.out.println( "\nIterating with Cursor" );
			// As for RandomAccess, we can reuse the same cursor across
			// elements.
			final Cursor< DoubleType > c = x.values().cursor();
			for ( int i = 0; i < x.numElements(); ++i )
			{
				x.elementIndex().set( i );
				// Since we reused the same cursor across elements, we must
				// reset it before iterating the next element's value:
				c.reset();
				while ( c.hasNext() )
				{
					c.fwd();
					System.out.println( i + ": cursor: value = " + c.get().get() );
				}
				// Well of course our cursor has only one value to yield, but
				// the same code works for vector and matrix properties as well,
				// in which case the cursor iterates all components of the
				// current element's value.
			}
			// prints:
			// 0: cursor: value = 1.0
			// 1: cursor: value = 4.0
			// 2: cursor: value = 7.0
			// For a vector or var-length property, the cursor iterates the
			// components of the current element's value (step 12).

			// There are convenience shortcuts that avoid going through
			// values() and randomAccess(). getAt() returns the value of the
			// current element, whatever its per-element dimensionality:
			System.out.println( "\nGetting values with getAt()" );
			for ( int i = 0; i < x.numElements(); ++i )
			{
				x.elementIndex().set( i );
				System.out.println( i + ": getAt() = " + x.getAt().get() );
			}
			// prints the same. For a vector property, getAt( p ) returns its
			// p-th component; getAt( p, q ) the (p, q) entry of a matrix
			// property, etc.

			// ------------------------------------------------------------------------
			// An optional property.
			// ------------------------------------------------------------------------
			/*
			 * Let's read the spheres of step 4, in which the radius property is
			 * OPTIONAL: some nodes have no radius measured, and the write side
			 * recorded them as missing. The "missing" array of the property
			 * flags them.
			 */
			final Path spheresPath = Tutorial01MinimalGraph.tutorialDir.resolve( "spheres-missing.zarr" );
			try (N5Reader spheresN5 = IoUtils.openZarrReader( spheresPath.toString() ))
			{
				final GeffProperty< DoubleType > radius = PropertyReader.loadProperty( spheresN5, "radius", new ElementIndex(),
						"nodes/props/radius/values", "nodes/props/radius/missing", null );
				System.out.println( "\nradius = " + radius );
				// prints:
				// radius = GeffProperty<DoubleType>{identifier="radius",
				// scalar, optional}
				//
				// Note the "optional": the property has a "missing" array.

				for ( int i = 0; i < radius.numElements(); ++i )
				{
					radius.elementIndex().set( i );
					System.out.println( i + ": isMissing = " + radius.isMissing() + ", value = "
							+ ( radius.isMissing() ? "-" : radius.getAt().get() ) );
				}
				// prints:
				// 0: isMissing = false, value = 0.5
				// 1: isMissing = true, value = -
				// 2: isMissing = false, value = 0.7

				// WARNING: reading an optional property without gating on
				// isMissing() does NOT fail. It silently returns whatever the
				// "values" array holds for the missing elements. The write side
				// never touches the values of missing elements (their accessor
				// returned null), so what you read is the array default, 0.0
				// for numeric types. That is unspecified data, and it can pass
				// for a legitimate value.
				for ( int i = 0; i < radius.numElements(); ++i )
				{
					radius.elementIndex().set( i );
					System.out.println( i + ": ungated getAt() = " + radius.getAt().get() );
				}
				// prints:
				// 0: ungated getAt() = 0.5
				// 1: ungated getAt() = 0.0 <- nonsense
				// 2: ungated getAt() = 0.7
				//
				// The missing-ness lives only in the "missing" mask, consulted
				// through isMissing(). Step 12 introduces Suppliers that
				// combine "values" and "missing": a missing element then
				// yields an empty Maybe, so you cannot mistake it for a value.
			}

			// ------------------------------------------------------------------------
			// Decorators: changing the property type.
			// ------------------------------------------------------------------------
			/*
			 * There are various decorators to wrap a GeffProperty, for example
			 * changing its type. Here we turn the DoubleType "x" property into
			 * a FloatType one:
			 */
			final GeffProperty< FloatType > fx = x.convert( FloatType::new );
			fx.elementIndex().set( 0 );
			System.out.println( "\nfx = " + fx + ", fx.getAt() = " + fx.getAt().get() );
			// prints:
			// fx = GeffProperty<FloatType>{identifier="x", scalar}, fx.getAt()
			// = 1.0
			//
			// When using the annotation-based constructor parameters (step
			// 14), this happens automatically under the hood: given this
			// parameter
			//
			// @FromProperty("pos") float[] pos
			//
			// the framework sees that the value must come from a vector
			// property with identifier "pos", and converts it if needed.
		}
	}
}
