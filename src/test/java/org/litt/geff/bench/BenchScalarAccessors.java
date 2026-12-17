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
package org.litt.geff.bench;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.function.ToLongFunction;

import org.apache.commons.io.FileUtils;
import org.janelia.saalfeldlab.n5.N5Writer;
import org.litt.geff.GeffException;
import org.litt.geff.io.GeffPropertyWriter;
import org.litt.geff.io.IoUtils;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.FunctionTypes.ToNullableDoubleFunction;
import org.litt.geff.props.FunctionTypes.ToNullableIntFunction;

/**
 * A simple benchmark for the scalar property accessors, taken BEFORE and AFTER
 * the migration of the scalar accessors from the primitive families
 * (ToDoubleFunction, ...) to the boxed families (Function&lt;O, Double&gt;,
 * ..., with null meaning "missing").
 * <p>
 * It measures two things, for a graph of {@link #N} nodes:
 * <ul>
 * <li><b>Harvest</b>: the cost of pulling the values out of the objects through
 * the accessors and building the properties, without any I/O —
 * {@link GeffPropertyWriter#createGeffProperties()}. This is where the accessor
 * cost (and, after the migration, the boxing of the returned values)
 * lands.</li>
 * <li><b>Full write</b>: harvest + Zarr writing, for context — the I/O
 * dominates there, and the accessor cost should barely move the needle.</li>
 * </ul>
 * The accessors are registered through explicitly typed locals, so the same
 * file runs before the migration (primitive types) and after (boxed types):
 * only the declared types of the accessor locals change.
 */
public class BenchScalarAccessors
{

	static final int N = 1_000_000;

	record P( long id, double x, double y, double z, int t )
	{}

	public static final void main( final String[] args ) throws IOException, GeffException
	{
		System.out.println( "Benchmarking " + N + " nodes, accessors: id, x, y, z (double), t (int)" );

		// The data. A little arithmetic, so that the JIT does not
		// constant-fold.
		final P[] data = new P[ N ];
		for ( int i = 0; i < N; i++ )
			data[ i ] = new P( i, Math.sin( i ), Math.cos( i ), Math.sqrt( i ), i % 7 );

		final ToLongFunction< P > idFn = P::id;
		final ToNullableDoubleFunction< P > xFn = P::x;
		final ToNullableDoubleFunction< P > yFn = P::y;
		final ToNullableDoubleFunction< P > zFn = P::z;
		final ToNullableIntFunction< P > tFn = P::t;

		final GeffPropertyWriter< P > writer = new GeffPropertyWriter<>( Arrays.asList( data ), ElementType.NODE );
		writer.id( idFn, "<u8" )
				.add( "x", xFn )
				.add( "y", yFn )
				.add( "z", zFn )
				.add( "t", tFn );

		// --------------------------------------------------------------------
		// Harvest only: accessor + property building, no I/O.
		// --------------------------------------------------------------------
		final int warmup = 3, measured = 5;
		for ( int r = 0; r < warmup; r++ )
			writer.createGeffProperties();

		System.out.println( "\nHarvest (createGeffProperties, no I/O):" );
		long best = Long.MAX_VALUE;
		for ( int r = 0; r < measured; r++ )
		{
			final long t0 = System.nanoTime();
			writer.createGeffProperties();
			final long dt = System.nanoTime() - t0;
			best = Math.min( best, dt );
			System.out.printf( "  run %d: %8.1f ms  (%5.1f ns/elem)%n", r, dt / 1e6, ( double ) dt / N );
		}
		System.out.printf( "  best:  %8.1f ms  (%5.1f ns/elem)%n", best / 1e6, ( double ) best / N );

		// --------------------------------------------------------------------
		// Full write: harvest + Zarr I/O.
		// --------------------------------------------------------------------
		final Path path = Path.of( "samples/bench/scalars.zarr" );
		System.out.println( "\nFull write (harvest + Zarr I/O):" );
		for ( int r = 0; r < warmup + 1; r++ )
		{
			FileUtils.deleteDirectory( path.toFile() );
			final long t0 = System.nanoTime();
			try (N5Writer n5 = IoUtils.createZarrWriter( path.toString() ))
			{
				writer.write( n5 );
			}
			final long dt = System.nanoTime() - t0;
			if ( r >= warmup )
				System.out.printf( "  run %d: %8.1f ms  (%5.1f ns/elem)%n", r, dt / 1e6, ( double ) dt / N );
			else
				System.out.printf( "  warmup %d: %8.1f ms%n", r, dt / 1e6 );
		}
	}
}
