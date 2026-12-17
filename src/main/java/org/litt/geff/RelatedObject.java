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
package org.litt.geff;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.Objects;

import com.google.gson.annotations.SerializedName;

/**
 * A single entry of the {@code geff/related_objects} metadata, describing data
 * associated with the graph. The types {@code labels}, {@code image} and
 * {@code geff} have a defined meaning; other types are also allowed.
 * <p>
 * Paths are relative to the geff directory — the group that holds the graph
 * and its geff attribute — with POSIX-style separators (see the "Tips and
 * Tricks" page of the GEFF documentation): a bare path designates a group
 * <em>inside</em> the geff group (a nested geff), while a path starting with
 * {@code ..} climbs out of it (an object stored next to the graph). The
 * convention is that all related objects are siblings of the geff group
 * within the top-level zarr group. Use {@link #resolve(String)} to resolve a
 * path against a geff group.
 *
 * @see <a href=
 *      "https://liveimagetrackingtools.org/geff/latest/specification/">GEFF
 *      specification</a>
 * @see <a href=
 *      "https://liveimagetrackingtools.org/geff/main/tips-and-tricks/">Relative
 *      paths in the GEFF documentation</a>
 * @author Jean-Yves Tinevez
 */
public class RelatedObject
{

	// Defined types
	public static final String TYPE_LABELS = "labels";

	public static final String TYPE_IMAGE = "image";

	public static final String TYPE_GEFF = "geff";

	/**
	 * The type of the related object: {@link #TYPE_LABELS} for label images,
	 * {@link #TYPE_IMAGE} for raw images, {@link #TYPE_GEFF} for GEFFception
	 * (a nested geff file), or any other application-defined type.
	 */
	@SerializedName( "type" )
	private String type;

	/**
	 * Path of the related object, relative to the geff directory (see the
	 * class javadoc for the exact convention). Required by the GEFF schema.
	 * See {@link #resolve(String)} to resolve it against a geff group.
	 */
	@SerializedName( "path" )
	private String path;

	/**
	 * The node property that links this related object to the nodes of the
	 * graph. Its meaning depends on the type: for a {@link #TYPE_LABELS}
	 * object it is the node property that specifies the label of each node in
	 * the label image (typically the special {@code seg_id} property, whose
	 * values need not be unique across time points); for a {@link #TYPE_GEFF}
	 * object its values are the node ids of the nested geff — typically a
	 * track or lineage id, so that properties computed for an entire tracklet
	 * or lineage live in the nested graph instead of being duplicated on
	 * every node. It has no meaning for an {@link #TYPE_IMAGE} object. The
	 * schema does not require it for any type: a nested geff without a
	 * mapping is allowed. Before geff-spec v1.2.1, this field was called
	 * {@code label_prop}; both names are accepted when reading, and
	 * {@code node_prop} is written.
	 */
	@SerializedName( value = "node_prop", alternate = { "label_prop" } )
	private String nodeProp;

	/**
	 * Default constructor
	 */
	public RelatedObject()
	{}

	/**
	 * Constructor with the required fields.
	 *
	 * @param type
	 *            the type of the related object, e.g. {@code "image"}
	 * @param path
	 *            the path of the related object, relative to the geff
	 *            attributes file
	 */
	public RelatedObject( final String type, final String path )
	{
		this.type = type;
		this.path = path;
	}

	/**
	 * Constructor with all fields.
	 *
	 * @param type
	 *            the type of the related object, e.g. {@code "labels"}
	 * @param path
	 *            the path of the related object, relative to the geff
	 *            attributes file
	 * @param nodeProp
	 *            the node property that links the related object to the nodes
	 *            of the graph
	 */
	public RelatedObject( final String type, final String path, final String nodeProp )
	{
		this.type = type;
		this.path = path;
		this.nodeProp = nodeProp;
	}

	/**
	 * Creates a label image related object ({@link #TYPE_LABELS}).
	 *
	 * @param path
	 *            the path of the label image, relative to the geff directory
	 *            (see {@link RelatedObject} for the exact convention)
	 * @param nodeProp
	 *            the node property storing the label of each node in the
	 *            label image, typically the special {@code seg_id} property
	 *            of the specification
	 * @return a new labels related object.
	 */
	public static RelatedObject labels( final String path, final String nodeProp )
	{
		return new RelatedObject( TYPE_LABELS, path, nodeProp );
	}

	/**
	 * Creates a raw image related object ({@link #TYPE_IMAGE}).
	 *
	 * @param path
	 *            the path of the image, relative to the geff directory (see
	 *            {@link RelatedObject} for the exact convention)
	 * @return a new image related object.
	 */
	public static RelatedObject image( final String path )
	{
		return new RelatedObject( TYPE_IMAGE, path );
	}

	/**
	 * Creates a nested geff related object ({@link #TYPE_GEFF}, GEFFception)
	 * without a node property mapping — the mapping is optional.
	 *
	 * @param path
	 *            the path of the nested geff, relative to the geff directory
	 *            (see {@link RelatedObject} for the exact convention)
	 * @return a new geff related object.
	 */
	public static RelatedObject geff( final String path )
	{
		return new RelatedObject( TYPE_GEFF, path );
	}

	/**
	 * Creates a nested geff related object ({@link #TYPE_GEFF}, GEFFception),
	 * mapping the nodes of the declaring graph to the nodes of the nested
	 * one: the values of {@code nodeProp} are the node ids of the nested
	 * geff, so node {@code i} of this graph maps to the node with id
	 * {@code nodeProp(i)} of the nested graph. The property is typically a
	 * track or lineage id, for properties that apply to an entire tracklet
	 * or lineage rather than to an individual node.
	 *
	 * @param path
	 *            the path of the nested geff, relative to the geff directory
	 *            (see {@link RelatedObject} for the exact convention)
	 * @param nodeProp
	 *            the node property of this graph whose values are the node
	 *            ids of the nested geff
	 * @return a new geff related object.
	 */
	public static RelatedObject geff( final String path, final String nodeProp )
	{
		return new RelatedObject( TYPE_GEFF, path, nodeProp );
	}

	public String getType()
	{
		return type;
	}

	public void setType( final String type )
	{
		this.type = type;
	}

	/**
	 * Returns whether this related object is a label image
	 * ({@link #TYPE_LABELS}).
	 *
	 * @return {@code true} if this is a labels object.
	 */
	public boolean isLabels()
	{
		return TYPE_LABELS.equals( type );
	}

	/**
	 * Returns whether this related object is a raw image
	 * ({@link #TYPE_IMAGE}).
	 *
	 * @return {@code true} if this is an image object.
	 */
	public boolean isImage()
	{
		return TYPE_IMAGE.equals( type );
	}

	/**
	 * Returns whether this related object is a nested geff
	 * ({@link #TYPE_GEFF}, GEFFception).
	 *
	 * @return {@code true} if this is a geff object.
	 */
	public boolean isGeff()
	{
		return TYPE_GEFF.equals( type );
	}

	public String getPath()
	{
		return path;
	}

	public void setPath( final String path )
	{
		this.path = path;
	}

	/**
	 * Returns the node property that links this related object to the nodes
	 * of the graph (see the field javadoc for its per-type meaning), or
	 * {@code null} if there is none.
	 *
	 * @return the node property name, or {@code null}.
	 */
	public String getNodeProp()
	{
		return nodeProp;
	}

	public void setNodeProp( final String nodeProp )
	{
		this.nodeProp = nodeProp;
	}

	/**
	 * Resolves the path of this related object against the geff group it is
	 * declared in, following the convention of the GEFF specification: the path
	 * is relative to the geff directory. A bare path designates a group
	 * <em>inside</em> the geff group (the GEFFception case: a nested geff); a
	 * path starting with {@code ..} climbs out of the geff group, into the
	 * group that contains it (the sibling case: a label image or raw image
	 * stored next to the graph).
	 * <p>
	 * Examples, with a geff group {@code "core.geff"}:
	 *
	 * <pre>{@code
	 * new RelatedObject( "geff", "tracklet.geff" ).resolve( "core.geff" )
	 *     → "core.geff/tracklet.geff"
	 * new RelatedObject( "labels", "../segmentation/" ).resolve( "core.geff" )
	 *     → "segmentation"
	 * new RelatedObject( "labels", "../segmentation/" ).resolve( "/" )
	 *     → "../segmentation"    (the container root is the geff group)
	 * }</pre>
	 *
	 * @param geffGroup
	 *            the geff group the related object is declared in, relative to
	 *            the container root; {@code null}, the empty string or
	 *            {@code "/"} for the container root itself
	 * @return the resolved path, relative to the container root, or
	 *         {@code null} if this related object has no path.
	 */
	public String resolve( final String geffGroup )
	{
		if ( path == null || path.isEmpty() )
			return null;

		// The base: the geff group, normalized. Null, empty or "/" is the
		// container root.
		final Deque< String > segments = new ArrayDeque<>();
		if ( geffGroup != null && !geffGroup.isEmpty() && !geffGroup.equals( "/" ) )
			Arrays.stream( geffGroup.split( "/" ) )
					.filter( s -> !s.isEmpty() && !s.equals( "." ) )
					.forEach( segments::addLast );

		// Apply the object path to it, segment by segment.
		for ( final String segment : path.split( "/" ) )
		{
			if ( segment.isEmpty() || segment.equals( "." ) )
				continue;
			if ( segment.equals( ".." ) )
			{
				if ( segments.isEmpty() )
					segments.addLast( ".." ); // Climbs above the container.
				else
					segments.removeLast();
			}
			else
				segments.addLast( segment );
		}
		return String.join( "/", segments );
	}

	/**
	 * Validates this related object according to the GEFF schema rules.
	 *
	 * @throws IllegalArgumentException
	 *             if the type or the path is null or empty, or if a
	 *             {@code node_prop} is set on an image object.
	 */
	public void validate()
	{
		if ( type == null || type.trim().isEmpty() )
			throw new IllegalArgumentException( "Related object type cannot be null or empty." );

		if ( path == null || path.trim().isEmpty() )
			throw new IllegalArgumentException( "Related object path cannot be null or empty." );

		if ( nodeProp != null && !nodeProp.trim().isEmpty() && TYPE_IMAGE.equals( type ) )
			throw new IllegalArgumentException( "Related object of type '" + type
					+ "' cannot have a node_prop: images are not linked to the graph through a node property." );
	}

	@Override
	public String toString()
	{
		return String.format( "RelatedObject{type=%s, path=%s, nodeProp=%s}", type, path, nodeProp );
	}

	@Override
	public boolean equals( final Object o )
	{
		if ( !( o instanceof RelatedObject ) )
			return false;
		final RelatedObject that = ( RelatedObject ) o;
		return Objects.equals( type, that.type ) && Objects.equals( path, that.path )
				&& Objects.equals( nodeProp, that.nodeProp );
	}

	@Override
	public int hashCode()
	{
		return Objects.hash( type, path, nodeProp );
	}
}
