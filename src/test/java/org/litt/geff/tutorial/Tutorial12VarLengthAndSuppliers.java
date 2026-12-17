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
import java.util.OptionalDouble;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

import org.apache.commons.io.FileUtils;
import org.janelia.saalfeldlab.n5.N5Reader;
import org.janelia.saalfeldlab.n5.N5Writer;
import org.litt.geff.GeffException;
import org.litt.geff.GeffMetadata;
import org.litt.geff.io.GeffPropertyWriter;
import org.litt.geff.io.IoUtils;
import org.litt.geff.io.PropertyReader;
import org.litt.geff.props.ElementIndex;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.GeffProperty;
import org.litt.geff.props.Maybe.MaybeFloatArray;
import org.litt.geff.props.Maybe.MaybeString;
import org.litt.geff.props.Suppliers;

import net.imglib2.type.numeric.real.DoubleType;
import net.imglib2.type.numeric.real.FloatType;

/**
 * Tutorial step 12: var-length properties, and the {@code Suppliers} helpers.
 * <p>
 * Step 11 read fixed-length, non-optional properties. This step completes the
 * picture: the per-element value of a property can be a n-dimensional array of
 * variable length (the polygon of step 5, the mesh of step 8), and it can be
 * missing (step 4). The reading side exposes both, and the {@code Suppliers}
 * class is the bridge towards plain Java: it turns a {@code GeffProperty} into
 * {@code Supplier}s of primitives, arrays, {@code Optional} or {@code Maybe}
 * objects, taking care of the missing mask along the way.
 * <p>
 * We read the meshes of step 8. Vertices are a var-length, optional property.
 * The we read a small string property, written in this very tutorial.
 */
public class Tutorial12VarLengthAndSuppliers
{

	public static final void main( final String[] args ) throws IOException, GeffException
	{
		// ------------------------------------------------------------------------
		// A var-length property, manually.
		// ------------------------------------------------------------------------
		/*
		 * We load manually once more. For the same reason as in step 11, to see
		 * what a property IS; a true reader loads all properties of an element
		 * type in one call (step 13).
		 *
		 * The mesh vertices of step 8 are var-length, so we give THREE array
		 * paths to loadProperty: the property is var-length, so it has a "data"
		 * array in addition to the "values" and "missing" ones.
		 */
		final Path meshesPath = Tutorial01MinimalGraph.tutorialDir.resolve( "meshes.zarr" );
		try (N5Reader n5 = IoUtils.openZarrReader( meshesPath.toString() ))
		{
			final GeffProperty< FloatType > mesh = PropertyReader.loadProperty( n5, "mesh_vertices", new ElementIndex(),
					"nodes/props/mesh_vertices/values",
					"nodes/props/mesh_vertices/missing",
					"nodes/props/mesh_vertices/data" );
			System.out.println( "\nmesh = " + mesh );
			// prints:
			// mesh = GeffProperty<FloatType>{identifier="mesh_vertices",
			// varlength[2], optional}
			//
			// The per-element value of this property is 2-dimensional: an
			// array of n vertices, each with 3 coordinates (x, y, z). The
			// number of vertices is a property of EACH element: it varies
			// from element to element. And some elements have no mesh at all
			// ("optional").

			System.out.println( "mesh.numElements() = " + mesh.numElements() );
			System.out.println( "mesh.numDimensions() = " + mesh.numDimensions() );
			// prints:
			// mesh.numElements() = 3
			// mesh.numDimensions() = 2
			//
			// What lands on disk is worth a detour. For a var-length
			// property, the Zarr "values" array does NOT hold the values: it
			// holds one row per element, [offset, shape...], where offset is
			// the position of the element's data in the "data" array, and
			// shape is the shape of the per-element array in NUMPY order
			// (slowest axis first): [n_vertices, 3] for a mesh. The "data"
			// array holds the payload of all the elements concatenated, in
			// C-order: for a mesh, x0,y0,z0, x1,y1,z1, ... — X,Y,Z
			// interleaved per vertex, exactly the flat convention of the
			// write side.
			//
			// The reader reassembles this: values() exposes the current
			// element's array as a slice over the "data" array, with the
			// imglib2 dimensions the numpy ones REVERSED (as always when a
			// Zarr array enters the imglib2 world): imglib2 dimension 0 is
			// the coordinates, dimension 1 the vertices — the vertices are
			// in the last, fastest dimension, so that iterating the slice
			// with a cursor walks the flat array in X,Y,Z interleaved order.

			// The per-element SHAPE varies: element 0 and 1 carry a
			// tetrahedron (4 vertices), element 2 is missing. Let's iterate:
			for ( int i = 0; i < mesh.numElements(); ++i )
			{
				mesh.elementIndex().set( i );
				final StringBuilder shape = new StringBuilder();
				for ( int d = 0; d < mesh.numDimensions(); ++d )
					shape.append( d == 0 ? "" : "x" ).append( mesh.values().max( d ) - mesh.values().min( d ) + 1 );
				System.out.println( i + ": isMissing = " + mesh.isMissing() + ", values() shape = " + shape );
			}
			// prints:
			// 0: isMissing = false, values() shape = 3x4
			// 1: isMissing = false, values() shape = 3x4
			// 2: isMissing = true, values() shape = 0x0
			//
			// For a MISSING element, values() is an EMPTY interval: 0x0. But
			// the missing mask remains the authority — isMissing() is the
			// reliable way to detect a missing element.

			// Reading the values: getAt( p, q ) takes imglib2 indices, so
			// (p, q) = (coordinate, vertex). Let's read the first vertex of
			// element 0, the cell centered at (10.5, 20.5, 30.5):
			mesh.elementIndex().set( 0 );
			System.out.println( "\nElement 0, vertex 0: x = " + mesh.getAt( 0, 0 ).get()
					+ ", y = " + mesh.getAt( 1, 0 ).get()
					+ ", z = " + mesh.getAt( 2, 0 ).get() );
			// prints:
			// Element 0, vertex 0: x = 11.654701, y = 21.654701, z = 31.654701
			//
			// And the warning of step 11 applies as-is: reading a MISSING
			// element without gating on isMissing() returns unspecified
			// data — here, whatever the payload array holds at the offset
			// of the missing element. Suppliers, below, take care of the
			// mask.

			// ------------------------------------------------------------------------
			// Suppliers: the consumer-facing idiom.
			// ------------------------------------------------------------------------
			/*
			 * The GeffProperty abstraction is built on imglib2. Many consumers
			 * do not want an imglib2 API: they want a double, a double[], or an
			 * Optional/Java-object wrapper for the missing case. The Suppliers
			 * class adapts a GeffProperty to such functional interfaces.
			 *
			 * Crucially, a supplier reads the CURRENT element: it closes over
			 * the element index shared with the property. You set the element
			 * with elementIndex().set( i ), then call the supplier. This is
			 * exactly how the annotation-based constructors of step 14 feed
			 * their parameters.
			 */

			// A vector supplier for the mesh vertices. The property type is
			// FloatType (the mesh dtype is float32 per the spec), so the
			// supplier returns a float[]:
			final Supplier< float[] > meshSupplier = Suppliers.asFloatArraySupplier( mesh );
			for ( int i = 0; i < mesh.numElements(); ++i )
			{
				mesh.elementIndex().set( i );
				if ( mesh.isMissing() )
					System.out.println( i + ": missing" );
				else
				{
					final float[] verts = meshSupplier.get();
					System.out.println( i + ": mesh of " + ( verts.length / 3 ) + " vertices, first vertex: ( "
							+ verts[ 0 ] + ", " + verts[ 1 ] + ", " + verts[ 2 ] + " )" );
				}
			}
			// prints:
			// 0: mesh of 4 vertices, first vertex: ( 11.654701, 21.654701,
			// 31.654701 )
			// 1: mesh of 4 vertices, first vertex: ( 12.577351, 21.57735,
			// 31.57735 )
			// 2: missing
			//
			// Note the flat, X,Y,Z-interleaved order: the supplier walks the
			// slice with a cursor, which reproduces the C-order flattening
			// of the spec.

			// The optional case is handled by the Maybe* flavors: the
			// supplier returns a Maybe object that reports whether the
			// element is present:
			final Supplier< MaybeFloatArray > meshMaybeSupplier = Suppliers.asMaybeFloatArraySupplier( mesh );
			for ( int i = 0; i < mesh.numElements(); ++i )
			{
				mesh.elementIndex().set( i );
				final MaybeFloatArray maybe = meshMaybeSupplier.get();
				if ( maybe.isPresent() )
					System.out.println( i + ": present, " + maybe.get().length / 3 + " vertices" );
				else
					System.out.println( i + ": empty Maybe" );
			}
			// prints:
			// 0: present, 4 vertices
			// 1: present, 4 vertices
			// 2: empty Maybe
			//
			// WARNING: the Maybe* suppliers REUSE a single Maybe instance
			// (and a single scratch array) across calls — no allocation per
			// element. Do not RETAIN the returned Maybe or its array: copy
			// what you need out of it before the next call.

			// Scalar suppliers work the same way. Let's read the "x"
			// property of the minimal graph of step 1 (scalar, not
			// optional):
			final Path minimalPath = Tutorial01MinimalGraph.tutorialDir.resolve( "minimal.zarr" );
			try (N5Reader minimalN5 = IoUtils.openZarrReader( minimalPath.toString() ))
			{
				@SuppressWarnings( "unchecked" )
				final GeffProperty< DoubleType > x = ( GeffProperty< DoubleType > ) PropertyReader.loadProperty( minimalN5, "x", new ElementIndex(),
						"nodes/props/x/values", null, null );
				final DoubleSupplier xSupplier = Suppliers.asDoubleSupplier( x );
				for ( int i = 0; i < x.numElements(); ++i )
				{
					x.elementIndex().set( i );
					System.out.println( i + ": x = " + xSupplier.getAsDouble() );
				}
				// prints:
				// 0: x = 1.0
				// 1: x = 4.0
				// 2: x = 7.0

				// And for an OPTIONAL scalar, the OptionalDouble flavor
				// gates on the missing mask for you — the cure to the
				// ungated-read hazard of step 11:
				final Path spheresPath = Tutorial01MinimalGraph.tutorialDir.resolve( "spheres-missing.zarr" );
				try (N5Reader spheresN5 = IoUtils.openZarrReader( spheresPath.toString() ))
				{
					final GeffProperty< DoubleType > radius = PropertyReader.loadProperty( spheresN5, "radius", new ElementIndex(),
							"nodes/props/radius/values", "nodes/props/radius/missing", null );
					final Supplier< OptionalDouble > radiusSupplier = Suppliers.asOptionalDoubleSupplier( radius );
					for ( int i = 0; i < radius.numElements(); ++i )
					{
						radius.elementIndex().set( i );
						final OptionalDouble r = radiusSupplier.get();
						System.out.println( i + ": radius = " + ( r.isPresent() ? r.getAsDouble() : "MISSING" ) );
					}
					// prints:
					// 0: radius = 0.5
					// 1: radius = MISSING
					// 2: radius = 0.7
					//
					// A MaybeDouble flavor exists as well (Maybe is the
					// allocation-free cousin of Optional, reused across
					// calls like its array flavors).
				}
			}

			// ------------------------------------------------------------------------
			// Strings, end to end.
			// ------------------------------------------------------------------------
			/*
			 * Strings are a special case: the Zarr arrays of the spec are
			 * numbers, but the GEFF specification mandates string values as a
			 * Zarr "string" dataset with the "vlen-utf8" codec (a variable-
			 * length UTF-8 extension). The write side hides this entirely
			 * behind a plain ToStringFunction accessor, and the read side
			 * exposes it through the asMaybeStringSupplier / asStringSupplier
			 * flavors. Let's write a small graph with labels, and read it
			 * back.
			 */
			final Path labelsPath = Tutorial01MinimalGraph.tutorialDir.resolve( "labels.zarr" );
			FileUtils.deleteDirectory( labelsPath.toFile() );

			record Labelled( long id, String label )
			{}
			final List< Labelled > nodes = List.of(
					new Labelled( 0, "apical" ),
					new Labelled( 1, "basal" ),
					new Labelled( 2, "side" ) );

			final GeffPropertyWriter< Labelled > nodeWriter = new GeffPropertyWriter<>( nodes, ElementType.NODE );
			nodeWriter.id( Labelled::id )
					.add( "label", Labelled::label );
			final GeffMetadata metadata = GeffMetadata.builder()
					.fillFrom( nodeWriter )
					.build();
			try (N5Writer n5w = IoUtils.createZarrWriter( labelsPath.toString() ))
			{
				nodeWriter.write( n5w );
				metadata.write( n5w );
			}

			// And read the labels back, via the string supplier. Discovery
			// on read goes through the metadata, which now reports the
			// property as dtype "str".
			try (N5Reader n5r = IoUtils.openZarrReader( labelsPath.toString() ))
			{
				final GeffProperties labelProps = PropertyReader.loadProperties( n5r, ElementType.NODE );
				final GeffProperty< String > label = labelProps.property( "label" );
				System.out.println( "\nlabel = " + label );
				// prints:
				// label = GeffProperty<String>{identifier="label", scalar}
				//
				// A 0-dimensional property: each element holds one String,
				// decoded from the vlen-utf8 chunks of the dataset.

				final Supplier< MaybeString > labelSupplier = Suppliers.asMaybeStringSupplier( label );
				for ( int i = 0; i < label.numElements(); ++i )
				{
					label.elementIndex().set( i );
					final MaybeString maybe = labelSupplier.get();
					System.out.println( i + ": label = " + maybe.get() );
				}
				// prints:
				// 0: label = apical
				// 1: label = basal
				// 2: label = side
				//
				// The asMaybeStringSupplier flavor gates on the missing mask
				// when the property is optional (add(..., ToMaybeStringFunction)).
			}
		}
	}
}
