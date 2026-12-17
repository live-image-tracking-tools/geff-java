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
package org.litt.geff.io;

import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Paths;

import org.janelia.saalfeldlab.n5.FileSystemKeyValueAccess;
import org.janelia.saalfeldlab.n5.N5Reader;
import org.janelia.saalfeldlab.n5.N5Writer;
import org.janelia.saalfeldlab.n5.zarr.N5ZarrReader;
import org.janelia.saalfeldlab.n5.zarr.v3.ZarrV3DatasetAttributes;
import org.janelia.saalfeldlab.n5.zarr.v3.ZarrV3DatasetAttributes.JsonAdapter;
import org.janelia.saalfeldlab.n5.zarr.v3.ZarrV3KeyValueReader;
import org.janelia.saalfeldlab.n5.zarr.v3.ZarrV3KeyValueWriter;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * The Zarr container layer: opens and creates Zarr/N5 readers and writers for
 * GEFF containers, knows whether a container is Zarr v2 or v3, and normalizes
 * the geff hierarchy group paths. Property datasets themselves are read by
 * {@link PropertyReader} and written by {@link PropertyWriter}; the two GEFF
 * data types n5-zarr does not support (bool and string) are handled by
 * {@link ZarrV3Bridge}.
 */
public class IoUtils
{

	/**
	 * Normalize {@code geffGroup} path such that it can be prepended to a
	 * dataset path within the geff.
	 * <p>
	 * The {@code geffGroup} may be null or {@code ""} (meaning the geff
	 * hierarchy is located in the container root. In this case, {@code ""} is
	 * returned.
	 * <p>
	 * Otherwise (the geff hierarchy is nested in a subgroup), {@code geffGroup}
	 * should end in a trailing slash. If there is no trailing slash, we append
	 * one. Leading slashes, empty components ({@code "//"}) and {@code "."}
	 * components are dropped; a {@code ".."} component is rejected.
	 */
	// package-private for testing; internal API
	static String normalizeGroupPath( final String geffGroup )
	{
		if ( geffGroup == null || geffGroup.isEmpty() )
			return "";

		/*
		 * Rebuild from components, rejecting parent references and dropping
		 * empty and current-directory components. This also removes leading
		 * slashes and collapses duplicated slashes.
		 */
		final StringBuilder sb = new StringBuilder();
		for ( final String component : geffGroup.split( "/" ) )
		{
			if ( component.isEmpty() || component.equals( "." ) )
				continue;
			if ( component.equals( ".." ) )
				throw new IllegalArgumentException( "The geff group path \"" + geffGroup + "\" must not contain \"..\" components." );
			sb.append( component ).append( "/" );
		}
		return sb.toString();
	}

	/**
	 * Open an {@link N5Reader} on a Zarr container, detecting the Zarr
	 * specification version: a container root holding a {@code zarr.json} file
	 * is read as Zarr v3, otherwise as Zarr v2 (the legacy {@code
	 * .zgroup} / {@code .zarray} / {@code .zattrs} layout).
	 *
	 * @param basePath
	 *            path to the Zarr container root
	 * @return an {@link N5Reader} for the container
	 */
	public static N5Reader openZarrReader( final String basePath )
	{
		if ( isZarrV3( basePath ) )
		{
			installZarrV3BoolAdapter();
			return new ZarrV3KeyValueReader( new FileSystemKeyValueAccess(), basePath, new GsonBuilder(), true );
		}
		return new N5ZarrReader( basePath, true );
	}

	/**
	 * n5-zarr 2.0.1 does not know the Zarr v3 {@code bool} data type (its
	 * {@link org.janelia.saalfeldlab.n5.zarr.v3.ZarrV3DataType} enum lacks it),
	 * so v3 arrays with {@code "data_type": "bool"} are not registered and
	 * cannot be read. GEFF uses bool arrays exactly once: the optional
	 * {@code missing} array of a property, which GEFF reads as uint8 and
	 * converts to a boolean imglib2 type anyway (see {@link #loadProperty}).
	 * <p>
	 * This method wraps n5-zarr's {@code ZarrV3DatasetAttributes.jsonAdapter}
	 * (a public, replaceable static) with a delegate that rewrites {@code
	 * "data_type": "bool"} metadata to {@code uint8} (same 1-byte layout,
	 * {@code fill_value} {@code false} → {@code 0}) before parsing. Callers
	 * that already hold a v3 reader are unaffected: the wrapper is installed
	 * before the reader is constructed and adapters are captured by reference
	 * at construction time.
	 */
	private static void installZarrV3BoolAdapter()
	{
		if ( boolAdapterInstalled )
			return;
		boolAdapterInstalled = true;
		final JsonAdapter original = ZarrV3DatasetAttributes.jsonAdapter;
		ZarrV3DatasetAttributes.jsonAdapter = new ZarrV3DatasetAttributes.JsonAdapter()
		{
			@Override
			public ZarrV3DatasetAttributes deserialize(
					final JsonElement json,
					final Type typeOfT,
					final JsonDeserializationContext context )
			{
				if ( json.isJsonObject() )
				{
					JsonObject obj = json.getAsJsonObject();
					final JsonElement dataType = obj.get( "data_type" );
					if ( dataType != null && dataType.isJsonPrimitive() && "bool".equals( dataType.getAsString() ) )
					{
						obj = obj.deepCopy();
						obj.addProperty( "data_type", "uint8" );
						final JsonElement fillValue = obj.get( "fill_value" );
						if ( fillValue != null && fillValue.isJsonPrimitive() )
							obj.addProperty( "fill_value", fillValue.getAsBoolean() ? 1 : 0 );
					}
					return original.deserialize( obj, typeOfT, context );
				}
				return original.deserialize( json, typeOfT, context );
			}
		};
	}

	private static volatile boolean boolAdapterInstalled = false;

	/**
	 * Returns true if the container root at the given path holds a {@code
	 * zarr.json} file, i.e. is a Zarr v3 container.
	 */
	public static boolean isZarrV3( final String basePath )
	{
		return Files.exists( Paths.get( basePath ).resolve( "zarr.json" ) );
	}

	/**
	 * Create a new Zarr container at the given path, as Zarr v3. GEFF only
	 * writes Zarr v3 containers; Zarr v2 files are read for backwards
	 * compatibility only.
	 *
	 * @param basePath
	 *            path to the Zarr container root (created if missing)
	 * @return an {@link N5Writer} for the container
	 */
	public static N5Writer createZarrWriter( final String basePath )
	{
		installZarrV3BoolAdapter();
		// Explicit nulls matter in geff metadata (e.g. unset optional display
		// hints are written as null); the Zarr v2 writer enabled them via
		// ZarrKeyValueReader.registerGson, so mirror that here.
		return new ZarrV3KeyValueWriter( new FileSystemKeyValueAccess(), basePath,
				new GsonBuilder().serializeNulls(), true );
	}
}
