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
package org.litt.geff.bind;

import java.lang.annotation.Annotation;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.function.Supplier;

import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.GeffProperty;
import org.litt.geff.props.GeffPropertyType;
import org.litt.geff.props.Maybe;
import org.litt.geff.props.Maybe.MaybeBoolean;
import org.litt.geff.props.Maybe.MaybeByte;
import org.litt.geff.props.Maybe.MaybeDouble;
import org.litt.geff.props.Maybe.MaybeFloat;
import org.litt.geff.props.Maybe.MaybeInt;
import org.litt.geff.props.Maybe.MaybeLong;
import org.litt.geff.props.Maybe.MaybeShort;
import org.litt.geff.props.VarLengthAsStringProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.imglib2.Dimensions;
import net.imglib2.FinalDimensions;
import net.imglib2.type.BooleanType;
import net.imglib2.type.logic.BoolType;
import net.imglib2.type.numeric.integer.GenericByteType;
import net.imglib2.type.numeric.integer.GenericIntType;
import net.imglib2.type.numeric.integer.GenericLongType;
import net.imglib2.type.numeric.integer.GenericShortType;
import net.imglib2.type.numeric.integer.UnsignedByteType;
import net.imglib2.type.numeric.integer.UnsignedIntType;
import net.imglib2.type.numeric.integer.UnsignedLongType;
import net.imglib2.type.numeric.integer.UnsignedShortType;
import net.imglib2.type.numeric.real.DoubleType;
import net.imglib2.type.numeric.real.FloatType;
import net.imglib2.util.Cast;
import net.imglib2.util.Intervals;

/**
 * The annotation framework for constructing elements from a GEFF properties
 * collection.
 * <p>
 * A client describes its element type with a <em>builder</em>: an object with a
 * single method annotated with {@link NodeConstructor} or
 * {@link EdgeConstructor}, whose parameters are annotated with {@link FromId}
 * or {@link FromProperty}. Binding the builder to a {@link GeffProperties}
 * collection &mdash; via {@link ElementCreator#of(Object, GeffProperties)} or
 * the convenience method {@link #buildElements(Object, GeffProperties)} &mdash;
 * yields an element factory that invokes the method once per element, feeding
 * each parameter from the matching property, with automatic type conversion
 * where needed.
 * <p>
 * Accepted parameter types:
 * <ul>
 * <li>primitive scalars ({@code boolean}, {@code byte}, {@code short},
 * {@code int}, {@code long}, {@code float}, {@code double});
 * <li>primitive arrays ({@code double[]} etc.) for vector properties; by
 * default any length matches, including var-length; use the
 * {@link FromProperty#length()} attribute to pin the expected length;
 * <li>{@code Maybe*} types ({@link MaybeDouble}, {@link MaybeInt}, &hellip;)
 * and {@code OptionalDouble}/{@code OptionalInt}/{@code OptionalLong} for
 * properties that may have missing values;
 * <li>{@code Optional<T>} / {@code Maybe<T>} and subclasses of {@link Maybe},
 * resolved recursively on their type argument;
 * <li>{@code String}, auto-converted from var-length uint8 properties (the way
 * GEFF stores strings);
 * <li>{@code GeffProperty<?>} as an escape hatch for edge cases not covered by
 * the standard type matching (no conversion checks are made).
 * </ul>
 * <p>
 * Example:
 *
 * <pre>
 * class MyBuilder
 * {
 * 	&#64;NodeConstructor
 * 	public void addNode(
 * 			&#64;FromId long id,
 * 			&#64;FromProperty( "x" ) double x,
 * 			&#64;FromProperty( "name" ) String name,
 * 			&#64;FromProperty( "radius" ) MaybeDouble radius )
 * 	{
 * 		// build your node here
 * 	}
 * }
 * Construction.buildElements( new MyBuilder(), nodeProps );
 * </pre>
 */
public class Construction
{

	private static final Logger LOG = LoggerFactory.getLogger( Construction.class );

	@Retention( RetentionPolicy.RUNTIME )
	@Target( ElementType.METHOD )
	public @interface NodeConstructor
	{}

	@Retention( RetentionPolicy.RUNTIME )
	@Target( ElementType.METHOD )
	public @interface EdgeConstructor
	{}

	@Retention( RetentionPolicy.RUNTIME )
	@Target( ElementType.PARAMETER )
	public @interface FromProperty
	{
		String value();

		/**
		 * The expected number of elements for constructor from vector
		 * properties. If this is -1, any length will match (including
		 * var-length).
		 */
		int length() default -1;
	}

	@Retention( RetentionPolicy.RUNTIME )
	@Target( ElementType.PARAMETER )
	public @interface FromId
	{}

	/**
	 * Find the method (there must be exactly one) in {@code targetClass}
	 * annotated with the given {@code annotationClass}.
	 *
	 * @param targetClass
	 *            the class to search; all public methods, including inherited
	 *            ones, are considered.
	 * @param annotationClass
	 *            the method annotation to look for (e.g.
	 *            {@link NodeConstructor} or {@link EdgeConstructor}).
	 * @return the unique annotated method.
	 * @throws IllegalArgumentException
	 *             if no method, or more than one method, is annotated.
	 */
	static Method getAnnotatedMethod( final Class< ? > targetClass, final Class< ? extends Annotation > annotationClass )
	{

		Method result = null;
		for ( final Method method : targetClass.getMethods() )
		{
			if ( method.getAnnotation( annotationClass ) != null )
			{
				if ( result != null )
					throw new IllegalArgumentException( "Multiple methods are annotated with @" + annotationClass.getSimpleName() );
				result = method;
			}
		}
		if ( result == null )
			throw new IllegalArgumentException( "No method annotated with @" + annotationClass.getSimpleName() + " found" );
		return result;
	}

	/**
	 * Extract {@code ConstructorParameter} parameters of the given
	 * {@code method}.
	 */
	static ResolvedConstructorParameter[] resolveConstructorParameters( final Method method )
	{
		final Type[] types = method.getGenericParameterTypes();
		final Annotation[][] annotations = method.getParameterAnnotations();
		final ResolvedConstructorParameter[] params = new ResolvedConstructorParameter[ types.length ];
		for ( int i = 0; i < params.length; i++ )
		{
			final ConstructorParameter param = ConstructorParameter.from( types[ i ], annotations[ i ] );
			params[ i ] = resolveConstructorParameter( param );
		}
		return params;
	}

	/**
	 * Information about one parameter of a constructor method (annotated with
	 * either {@link FromId} or {@link FromProperty}.
	 *
	 * @param type
	 *            the {@link java.lang.reflect.Type} of the method parameter
	 * @param identifier
	 *            the property identifier (or "id" if annotation is
	 *            {@code FromId})
	 * @param isId
	 *            {@code true} if annotation is {@code FromId}, {@code false}
	 *            otherwise
	 * @param length
	 *            the length, for fixed-length vector parameters. {@code -1} for
	 *            scalar or var-length vectors parameters.
	 */
	// TODO: Keep this internal and just return ResolvedConstructorParameter[]
	// for target method directly
	private record ConstructorParameter( Type type, String identifier, boolean isId, int length, boolean wrapped )
	{

		public ConstructorParameter( final Type type, final String identifier, final boolean isId, final int length )
		{
			this( type, identifier, isId, length, false );
		}

		public ConstructorParameter withType( final Type type )
		{
			return new ConstructorParameter( type, identifier, isId, length, wrapped );
		}

		/**
		 * Marks the type as wrapped in an {@code Optional} or {@code Maybe}, so
		 * that boxed scalar types are accepted for it.
		 */
		public ConstructorParameter asWrapped()
		{
			return new ConstructorParameter( type, identifier, isId, length, true );
		}

		/**
		 * Validate an annotated parameter of a constructor method and collect
		 * information into {@code ConstructorParameter}.
		 * <p>
		 * The {@code annotations} of a constructor parameter must contain
		 * exactly one {@code @FromProperty} or {@code @FromId} annotation.
		 *
		 * @param type
		 *            the type of the parameter
		 * @param annotations
		 *            the annotations on the parameter
		 * @return a new {@code ConstructorParameter} instance
		 */
		public static ConstructorParameter from(
				final Type type,
				final Annotation[] annotations )
		{

			final String error = "Every parameter must have exactly one @FromProperty or @FromId annotation";
			ConstructorParameter result = null;
			for ( final Annotation a : annotations )
			{
				if ( a instanceof FromProperty )
				{
					if ( result != null )
						throw new IllegalStateException( error );
					result = new ConstructorParameter( type, ( ( FromProperty ) a ).value(), false, ( ( FromProperty ) a ).length() );
				}
				else if ( a instanceof FromId )
				{
					if ( result != null )
						throw new IllegalStateException( error );
					result = new ConstructorParameter( type, "id", true, -1 );
				}
			}
			if ( result == null )
				throw new IllegalStateException( error );
			return result;
		}
	}

	/**
	 *
	 * @param identifier
	 *            property identifier
	 * @param propertyType
	 *            runtime type of a {@code GeffProperty} that matches this
	 *            constructor parameter
	 * @param rawType
	 *            the {@code Class} of the parameter, or nested {@code Class<T>}
	 *            if the parameter is {@code Optional<T>} or {@code Maybe<T>}.
	 * @param rawOptionalType
	 *            the {@code Class} of the parameter (for {@code Optional<T>}
	 *            this is {@code Optional.class})
	 */
	record ResolvedConstructorParameter( String identifier, boolean isId, GeffPropertyType propertyType, Class< ? > rawType, Class< ? > rawOptionalType )
	{

		public ResolvedConstructorParameter( final String identifier, final boolean isId, final GeffPropertyType propertyType, final Class< ? > rawType )
		{
			this( identifier, isId, propertyType, rawType, null );
		}

		public ResolvedConstructorParameter withOptionalType( final Class< ? > rawOptionalType )
		{
			return new ResolvedConstructorParameter( identifier, isId, propertyType.withOptional( true ), rawType, rawOptionalType );
		}
	}

	private static ResolvedConstructorParameter resolveConstructorParameter( final ConstructorParameter param )
	{

		final String identifier = param.identifier();
		final boolean isId = param.isId();
		final Class< ? > rawType = getRawType( param.type() );

		if ( rawType == boolean.class
				|| rawType == byte.class
				|| rawType == short.class
				|| rawType == int.class
				|| rawType == long.class
				|| rawType == float.class
				|| rawType == double.class )
		{
			final Class< ? > type = primitiveToImgLibType( rawType );
			final Dimensions dimensions = new FinalDimensions( new long[ 0 ] );
			final GeffPropertyType propertyType = new GeffPropertyType( type, false, false, dimensions );
			return new ResolvedConstructorParameter( identifier, isId, propertyType, rawType );

		}
		else if ( rawType == Boolean.class
				|| rawType == Byte.class
				|| rawType == Short.class
				|| rawType == Integer.class
				|| rawType == Long.class
				|| rawType == Float.class
				|| rawType == Double.class )
		{
			if ( !param.wrapped() )
				throw new IllegalArgumentException( "Boxed scalar type " + rawType.getName()
						+ " for property \"" + param.identifier() + "\" is only supported wrapped in Optional<...> or Maybe<...>. "
						+ "Use the primitive type " + unboxName( rawType ) + " for non-optional parameters." );
			final Class< ? > type = primitiveToImgLibType( unboxName( rawType ) );
			final Dimensions dimensions = new FinalDimensions( new long[ 0 ] );
			final GeffPropertyType propertyType = new GeffPropertyType( type, false, false, dimensions );
			return new ResolvedConstructorParameter( identifier, isId, propertyType, rawType );

		}
		else if ( rawType == boolean[].class
				|| rawType == byte[].class
				|| rawType == short[].class
				|| rawType == int[].class
				|| rawType == long[].class
				|| rawType == float[].class
				|| rawType == double[].class )
		{
			final Class< ? > type = primitiveToImgLibType( rawType.getComponentType() );
			// NB: if no expected length is specified in the annotation a
			// var-length property will also be accepted. (Or fixed-length,
			// which can always be treated as var-length.)
			final boolean varLength = param.length() < 0;
			final Dimensions dimensions = new FinalDimensions( new long[] { varLength ? 0 : param.length() } );
			final GeffPropertyType propertyType = new GeffPropertyType( type, varLength, false, dimensions );
			return new ResolvedConstructorParameter( identifier, isId, propertyType, rawType );

		}
		else if ( rawType == MaybeByte.class
				|| rawType == MaybeShort.class
				|| rawType == MaybeInt.class
				|| rawType == MaybeLong.class
				|| rawType == MaybeFloat.class
				|| rawType == MaybeDouble.class
				|| rawType == MaybeBoolean.class
				|| rawType == OptionalDouble.class
				|| rawType == OptionalLong.class
				|| rawType == OptionalInt.class )
		{
			final Class< ? > type = maybeToImgLibType( rawType );
			final Dimensions dimensions = new FinalDimensions( new long[ 0 ] );
			final GeffPropertyType propertyType = new GeffPropertyType( type, false, true, dimensions );
			return new ResolvedConstructorParameter( identifier, isId, propertyType, rawType, rawType );

		}
		else if ( rawType == Optional.class || rawType == Maybe.class )
		{
			final Type inner = ( ( ParameterizedType ) param.type() ).getActualTypeArguments()[ 0 ];
			final ResolvedConstructorParameter resolved = resolveConstructorParameter( param.withType( inner ).asWrapped() );
			return resolved.withOptionalType( rawType );

		}
		else if ( Maybe.class.isAssignableFrom( rawType ) )
		{
			final Type inner = getMaybeTypeArgument( param.type() );
			final ResolvedConstructorParameter resolved = resolveConstructorParameter( param.withType( inner ).asWrapped() );
			return resolved.withOptionalType( rawType );

		}
		else if ( rawType == String.class )
		{
			final Dimensions dimensions = new FinalDimensions( new long[ 0 ] );
			final GeffPropertyType propertyType = new GeffPropertyType( rawType, false, false, dimensions );
			return new ResolvedConstructorParameter( identifier, isId, propertyType, rawType, rawType );

		}
		else if ( rawType == GeffProperty.class )
		{
			// escape hatch for stuff we have not implemented yet.
			return new ResolvedConstructorParameter( identifier, isId, ESCAPE_HATCH, rawType );
		}
		throw new IllegalArgumentException( "Unsupported constructor parameter type " + param.type()
				+ " for property \"" + param.identifier() + "\". Supported types are primitive scalars, "
				+ "primitive arrays, Maybe*/Optional* wrappers, String, and GeffProperty<?>." );
	}

	private static Class< ? > getRawType( final Type t )
	{
		if ( t instanceof Class< ? > )
			return ( Class< ? > ) t;
		if ( t instanceof ParameterizedType )
			return ( Class< ? > ) ( ( ParameterizedType ) t ).getRawType();
		throw new IllegalArgumentException( "Unsupported parameter type " + t );
	}

	private static Class< ? > unboxName( final Class< ? > boxed )
	{
		if ( boxed == Boolean.class )
			return boolean.class;
		if ( boxed == Byte.class )
			return byte.class;
		if ( boxed == Short.class )
			return short.class;
		if ( boxed == Integer.class )
			return int.class;
		if ( boxed == Long.class )
			return long.class;
		if ( boxed == Float.class )
			return float.class;
		if ( boxed == Double.class )
			return double.class;
		throw new IllegalArgumentException( "Not a boxed scalar type: " + boxed );
	}

	private static Class< ? > primitiveToImgLibType( final Class< ? > primitive )
	{
		if ( primitive == boolean.class )
		{
			return BooleanType.class;
		}
		else if ( primitive == byte.class )
		{
			return GenericByteType.class;
		}
		else if ( primitive == short.class )
		{
			return GenericShortType.class;
		}
		else if ( primitive == int.class )
		{
			return GenericIntType.class;
		}
		else if ( primitive == long.class )
		{
			return GenericLongType.class;
		}
		else if ( primitive == float.class )
		{
			return FloatType.class;
		}
		else if ( primitive == double.class )
		{
			return DoubleType.class;
		}
		throw new IllegalArgumentException( "Unsupported primitive type " + primitive );
	}

	private static Class< ? > maybeToImgLibType( final Class< ? > maybe )
	{
		if ( maybe == MaybeBoolean.class )
		{
			return BooleanType.class;
		}
		else if ( maybe == MaybeByte.class )
		{
			return GenericByteType.class;
		}
		else if ( maybe == MaybeShort.class )
		{
			return GenericShortType.class;
		}
		else if ( maybe == MaybeInt.class || maybe == OptionalInt.class )
		{
			return GenericIntType.class;
		}
		else if ( maybe == MaybeLong.class || maybe == OptionalLong.class )
		{
			return GenericLongType.class;
		}
		else if ( maybe == MaybeFloat.class )
		{
			return FloatType.class;
		}
		else if ( maybe == MaybeDouble.class || maybe == OptionalDouble.class )
		{
			return DoubleType.class;
		}
		throw new IllegalArgumentException( "Unsupported Maybe type " + maybe
				+ ". Supported types are MaybeBoolean, MaybeByte, MaybeShort, MaybeInt, MaybeLong, "
				+ "MaybeFloat, MaybeDouble, OptionalInt, OptionalLong, and OptionalDouble." );
	}

	private static Type getMaybeTypeArgument( final Type maybe )
	{
		Type type = maybe;
		while ( type instanceof Class )
		{
			type = ( ( Class< ? > ) type ).getGenericSuperclass();
		}
		if ( type instanceof ParameterizedType )
		{
			final ParameterizedType pt = ( ParameterizedType ) type;
			if ( pt.getRawType() == Maybe.class )
			{
				final Type arg = pt.getActualTypeArguments()[ 0 ];
				if ( arg instanceof Class )
					return arg;
			}
		}
		throw new IllegalArgumentException( "Cannot resolve the type argument of Maybe subclass " + maybe
				+ ". The subclass must directly extend Maybe<T> with a concrete type argument." );
	}

	// We allow to take GeffProperty<?> as a constructor type for a field.
	// This will just match anything, so we bypass conversion checks.
	// This is intended to allow clients to adapt to weird edge cases that break
	// our standard type matching.
	// Ideally, these edge cases should be incorporated into geff-java, but we
	// don't want to block clients while we work on that ...
	static final GeffPropertyType ESCAPE_HATCH = new GeffPropertyType( null, false, false, new FinalDimensions( new long[ 0 ] ) );

	static GeffProperty< ? > convertToMatch(
			final GeffProperty< ? > sourceProperty,
			final GeffPropertyType targetType )
			throws GeffBindError
	{

		final GeffPropertyType sourceType = sourceProperty.propertyType();

		// special cases ...
		if ( targetType == ESCAPE_HATCH )
		{
			return sourceProperty;
		}
		else if ( isVarLengthUInt8Vector( sourceType ) && isString( targetType ) )
		{
			return new VarLengthAsStringProperty( Cast.unchecked( sourceProperty ) );
		}

		if ( sourceType.isOptional() && !targetType.isOptional() )
		{
			// If the target property is expected to always be present but the
			// source property may be missing, then the source property does not
			// match.
			throw new GeffConvertError( sourceType, targetType, "Source type is optional but target type is not." );
		}

		/*
		 * Var-length to var-length binding may flatten: the source entry can
		 * have more dimensions than the target (e.g. a polygon property
		 * stored as (n_points, 2) entries binds to a constructor parameter of
		 * type Optional<double[]>). Suppliers deliver values as flat arrays
		 * in C order, so the flattening is lossless.
		 */
		if ( sourceType.numDimensions() != targetType.numDimensions() && !( sourceType.isVarLength() && targetType.isVarLength() ) )
			throw new GeffConvertError( sourceType, targetType, "Dimensionality mismatch." );

		if ( !targetType.isVarLength() )
		{
			if ( sourceType.isVarLength() )
			{
				// If the target property is expected to be fixed-length but the
				// source property is var-length, then the source property does
				// not match.
				throw new GeffConvertError( sourceType, targetType, "Var-length property cannot be converted to fixed-length target type." );
			}
			else if ( !Intervals.equalDimensions( sourceType.dimensions(), targetType.dimensions() ) )
			{
				// If both source and target are fixed-length but with different
				// dimensions, then the source property does not match.
				throw new GeffConvertError( sourceType, targetType, "Source and target dimensions don't match." );
			}
		}

		if ( targetType.type().isAssignableFrom( sourceType.type() ) )
		{
			return sourceProperty;
		}
		else
		{
			// NB: we have to convert to a concrete type (e.g., UnsignedLongType
			// instead of GenericLongType).
			LOG.debug( "Converting property \"{}\" from {} to {}", sourceProperty.identifier(), sourceType, targetType );
			return sourceProperty.convert( convertTargetSupplier( targetType.type() ) );
		}
	}

	private static boolean isString( final GeffPropertyType propertyType )
	{
		return propertyType.numDimensions() == 0 && propertyType.type() == String.class;
	}

	// TODO: maybe doesn't even need to be var-length?
	private static boolean isVarLengthUInt8Vector( final GeffPropertyType propertyType )
	{
		return propertyType.isVarLength() && propertyType.numDimensions() == 1 && propertyType.type() == UnsignedByteType.class;
	}

	private static Supplier< ? > convertTargetSupplier( final Class< ? > targetType )
	{
		if ( targetType == BooleanType.class )
		{
			return BoolType::new;
		}
		else if ( targetType == GenericByteType.class )
		{
			return UnsignedByteType::new;
		}
		else if ( targetType == GenericShortType.class )
		{
			return UnsignedShortType::new;
		}
		else if ( targetType == GenericIntType.class )
		{
			return UnsignedIntType::new;
		}
		else if ( targetType == GenericLongType.class )
		{
			return UnsignedLongType::new;
		}
		else if ( targetType == FloatType.class )
		{
			return FloatType::new;
		}
		else if ( targetType == DoubleType.class )
		{
			return DoubleType::new;
		}
		throw new IllegalArgumentException( "No imglib2 type converter for target type " + targetType );
	}

	// ------ convenience builders --------

	/**
	 * Construct all elements of the node (or edge) properties collection,
	 * invoking the constructor methods of {@code target} for every element.
	 * This is the simple case of using {@link ElementCreator}: binding a
	 * builder object to a {@link GeffProperties} collection and looping over
	 * all elements.
	 * <p>
	 * The method returns nothing: the builder is the collector. It is free to
	 * accumulate the elements however it wants: append to a list, key them by
	 * id, wire them into a graph, etc. The framework cannot guess what to
	 * return. Retrieve the constructed elements from the builder afterwards.
	 *
	 * @param target
	 *            object with {@code @NodeConstructor} /
	 *            {@code @EdgeConstructor} methods.
	 * @param properties
	 *            the properties collection to construct from.
	 */
	public static void buildElements( final Object target, final GeffProperties properties ) throws Throwable
	{

		final ElementCreator c = ElementCreator.of( target, properties );
		for ( int i = 0; i < properties.numElements(); i++ )
		{
			c.createElement( i );
		}
	}

	// ------ exceptions --------

}
