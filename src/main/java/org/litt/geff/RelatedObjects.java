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

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * The collection of {@link RelatedObject} of a geff file, corresponding to the
 * {@code geff/related_objects} metadata. Since it extends {@link ArrayList},
 * it is serialized by Gson as a JSON array of {@link RelatedObject} objects,
 * as required by the GEFF specification.
 * <p>
 * Example:
 *
 * <pre>
 * final RelatedObjects relatedObjects = new RelatedObjects()
 *         .image( "../raw/" )
 *         .labels( "../segmentation/", "seg_id" );
 * metadata.setRelatedObjects( relatedObjects );
 * </pre>
 *
 * @see <a href=
 *      "https://liveimagetrackingtools.org/geff/latest/specification/">GEFF
 *      specification</a>
 * @author Jean-Yves Tinevez
 */
public final class RelatedObjects extends ArrayList< RelatedObject >
{

	private static final long serialVersionUID = 1L;

	/**
	 * Add a related object of type 'labels' with the specified path and node
	 * property.
	 *
	 * @param path
	 *            Path of the labels, relative to the geff directory (see
	 *            {@link RelatedObject} for the exact convention). It is
	 *            strongly recommended all related objects are stored as
	 *            siblings of the geff group within the top-level zarr group.
	 * @param nodeProp
	 *            Node property that links the labels to the nodes of the
	 *            graph: the property storing the label of each node in the
	 *            label image, typically the special {@code seg_id} property
	 *            of the specification.
	 * @return this RelatedObjects instance for method chaining.
	 */
	public RelatedObjects labels( final String path, final String nodeProp )
	{
		add( RelatedObject.labels( path, nodeProp ) );
		return this;
	}

	/**
	 * Add a related object of type 'image' with the specified path.
	 *
	 * @param path
	 *            Path of the image, relative to the geff directory (see
	 *            {@link RelatedObject} for the exact convention). It is
	 *            strongly recommended all related objects are stored as
	 *            siblings of the geff group within the top-level zarr group.
	 * @return this RelatedObjects instance for method chaining.
	 */
	public RelatedObjects image( final String path )
	{
		add( RelatedObject.image( path ) );
		return this;
	}

	/**
	 * Add a related object of type 'geff' with the specified path, for
	 * GEFFception (a geff file nested within another one).
	 *
	 * @param path
	 *            Path of the nested geff file, relative to the geff directory
	 *            (see {@link RelatedObject} for the exact convention).
	 * @return this RelatedObjects instance for method chaining.
	 */
	public RelatedObjects geff( final String path )
	{
		add( RelatedObject.geff( path ) );
		return this;
	}

	/**
	 * Add a related object of type 'geff' with the specified path and node
	 * property, for GEFFception (a geff file nested within another one),
	 * mapping the nodes of this graph to the nodes of the nested one.
	 * <p>
	 * The node property of this graph is the one whose values are the node
	 * ids of the nested geff file: node {@code i} of this graph maps to the
	 * node with id {@code nodeProp(i)} of the nested graph. The property is
	 * typically a track or lineage id, for properties that apply to an
	 * entire tracklet or lineage rather than to an individual node.
	 *
	 * @param path
	 *            Path of the nested geff file, relative to the geff directory
	 *            (see {@link RelatedObject} for the exact convention).
	 * @param nodeProp
	 *            Node property of this graph that maps its nodes to the node
	 *            ids of the nested geff file.
	 * @return this RelatedObjects instance for method chaining.
	 */
	public RelatedObjects geff( final String path, final String nodeProp )
	{
		add( RelatedObject.geff( path, nodeProp ) );
		return this;
	}

	/**
	 * Returns all the related objects of this collection.
	 *
	 * @return an unmodifiable view of the related objects.
	 */
	public List< RelatedObject > getObjects()
	{
		return List.copyOf( this );
	}

	/**
	 * Returns all the related objects of type 'image'.
	 *
	 * @return the image related objects.
	 */
	public List< RelatedObject > getImages()
	{
		return stream().filter( obj -> RelatedObject.TYPE_IMAGE.equals( obj.getType() ) ).collect( Collectors.toList() );
	}

	/**
	 * Returns all the related objects of type 'labels'.
	 *
	 * @return the labels related objects.
	 */
	public List< RelatedObject > getLabels()
	{
		return stream().filter( obj -> RelatedObject.TYPE_LABELS.equals( obj.getType() ) ).collect( Collectors.toList() );
	}

	/**
	 * Returns all the related objects of type 'geff', for GEFFception.
	 *
	 * @return the geff related objects.
	 */
	public List< RelatedObject > getGeffObjects()
	{
		return stream().filter( obj -> RelatedObject.TYPE_GEFF.equals( obj.getType() ) ).collect( Collectors.toList() );
	}

	/**
	 * Returns the paths of all the related objects of type 'image'.
	 *
	 * @return the paths of the image related objects.
	 */
	public List< String > getImagePaths()
	{
		return getImages().stream().map( RelatedObject::getPath ).collect( Collectors.toList() );
	}
}
