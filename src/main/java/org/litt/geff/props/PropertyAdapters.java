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
package org.litt.geff.props;

import java.util.Arrays;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;
import java.util.function.ToIntFunction;
import java.util.function.ToLongFunction;

import org.litt.geff.props.FunctionTypes.ToBooleanArrayFunction;
import org.litt.geff.props.FunctionTypes.ToBooleanFunction;
import org.litt.geff.props.FunctionTypes.ToByteArrayFunction;
import org.litt.geff.props.FunctionTypes.ToByteFunction;
import org.litt.geff.props.FunctionTypes.ToDoubleArrayFunction;
import org.litt.geff.props.FunctionTypes.ToFloatArrayFunction;
import org.litt.geff.props.FunctionTypes.ToFloatFunction;
import org.litt.geff.props.FunctionTypes.ToIntArrayFunction;
import org.litt.geff.props.FunctionTypes.ToLongArrayFunction;
import org.litt.geff.props.FunctionTypes.ToMaybeStringFunction;
import org.litt.geff.props.FunctionTypes.ToNullableBooleanFunction;
import org.litt.geff.props.FunctionTypes.ToNullableByteFunction;
import org.litt.geff.props.FunctionTypes.ToNullableDoubleFunction;
import org.litt.geff.props.FunctionTypes.ToNullableFloatFunction;
import org.litt.geff.props.FunctionTypes.ToNullableIntFunction;
import org.litt.geff.props.FunctionTypes.ToNullableLongFunction;
import org.litt.geff.props.FunctionTypes.ToNullableShortFunction;
import org.litt.geff.props.FunctionTypes.ToShortArrayFunction;
import org.litt.geff.props.FunctionTypes.ToShortFunction;
import org.litt.geff.props.FunctionTypes.ToStringFunction;
import org.litt.geff.props.Maybe.MaybeString;

import net.imglib2.FinalDimensions;
import net.imglib2.Point;
import net.imglib2.RandomAccess;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.type.logic.BoolType;
import net.imglib2.type.numeric.integer.UnsignedByteType;
import net.imglib2.type.numeric.integer.UnsignedIntType;
import net.imglib2.type.numeric.integer.UnsignedLongType;
import net.imglib2.type.numeric.integer.UnsignedShortType;
import net.imglib2.type.numeric.real.DoubleType;
import net.imglib2.type.numeric.real.FloatType;
import net.imglib2.util.IntervalIndexer;

public class PropertyAdapters {

    //-------------------------------------------------------------------------
    //  scalar
    //-------------------------------------------------------------------------

    public static <O> PropertyAdapter<O, UnsignedByteType> wrap(final String identifier, final ToByteFunction<O> supplier) {
        return scalar(identifier, UnsignedByteType::new, (type, obj) -> type.set(supplier.applyAsByte(obj)));
    }

    public static <O> PropertyAdapter<O, UnsignedShortType> wrap(final String identifier, final ToShortFunction<O> supplier) {
        return scalar(identifier, UnsignedShortType::new, (type, obj) -> type.set(supplier.applyAsShort(obj)));
    }

    public static <O> PropertyAdapter<O, UnsignedIntType> wrap(final String identifier, final ToIntFunction<O> supplier) {
        return scalar(identifier, UnsignedIntType::new, (type, obj) -> type.set(supplier.applyAsInt(obj)));
    }

    public static <O> PropertyAdapter<O, UnsignedLongType> wrap(final String identifier, final ToLongFunction<O> supplier) {
        return scalar(identifier, UnsignedLongType::new, (type, obj) -> type.set(supplier.applyAsLong(obj)));
    }

    public static <O> PropertyAdapter<O, FloatType> wrap(final String identifier, final ToFloatFunction<O> supplier) {
        return scalar(identifier, FloatType::new, (type, obj) -> type.set(supplier.applyAsFloat(obj)));
    }

    public static <O> PropertyAdapter<O, DoubleType> wrap(final String identifier, final ToDoubleFunction<O> supplier) {
        return scalar(identifier, DoubleType::new, (type, obj) -> type.set(supplier.applyAsDouble(obj)));
    }

    public static <O> PropertyAdapter<O, BoolType> wrap(final String identifier, final ToBooleanFunction<O> supplier) {
        return scalar(identifier, BoolType::new, (type, obj) -> type.set(supplier.applyAsBoolean(obj)));
    }

    public static <O> PropertyAdapter<O, String> wrap(final String identifier, final ToStringFunction<O> supplier) {
        final ValueRandomAccess<String> ra = new ValueRandomAccess<>("");
        final PropertyRAI<String> values = new PropertyRAI<>(new FinalDimensions(), ra);
        return new DefaultPropertyAdapter<>(identifier, false, false, values, obj -> ra.setValue(supplier.apply(obj)));
    }


    //-------------------------------------------------------------------------
    //  fixed-length vector
    //-------------------------------------------------------------------------

    public static <O> PropertyAdapter<O, UnsignedByteType> wrap(final String identifier, final ToByteArrayFunction<O> supplier, final int length) {
        return fixedLengthVector(identifier, UnsignedByteType::new, supplier, length, (type, data, i) -> type.set(data[i]));
    }

    public static <O> PropertyAdapter<O, UnsignedShortType> wrap(final String identifier, final ToShortArrayFunction<O> supplier, final int length) {
        return fixedLengthVector(identifier, UnsignedShortType::new, supplier, length, (type, data, i) -> type.set(data[i]));
    }

    public static <O> PropertyAdapter<O, UnsignedIntType> wrap(final String identifier, final ToIntArrayFunction<O> supplier, final int length) {
        return fixedLengthVector(identifier, UnsignedIntType::new, supplier, length, (type, data, i) -> type.set(data[i]));
    }

    public static <O> PropertyAdapter<O, UnsignedLongType> wrap(final String identifier, final ToLongArrayFunction<O> supplier, final int length) {
        return fixedLengthVector(identifier, UnsignedLongType::new, supplier, length, (type, data, i) -> type.set(data[i]));
    }

    /**
     * A fixed-length vector of 2 values built from two scalar accessors, e.g.
     * the {@code [source, target]} pair of node ids that identifies a graph
     * edge in the GEFF specification. The length is implicitly 2, and the
     * column order is the one of the accessors.
     */
    public static <O> PropertyAdapter<O, UnsignedByteType> wrap(final String identifier, final ToByteFunction<O> source, final ToByteFunction<O> target) {
        final ToByteArrayFunction<O> pair = o -> new byte[] { source.applyAsByte(o), target.applyAsByte(o) };
        return wrap(identifier, pair, 2);
    }

    public static <O> PropertyAdapter<O, UnsignedShortType> wrap(final String identifier, final ToShortFunction<O> source, final ToShortFunction<O> target) {
        final ToShortArrayFunction<O> pair = o -> new short[] { source.applyAsShort(o), target.applyAsShort(o) };
        return wrap(identifier, pair, 2);
    }

    public static <O> PropertyAdapter<O, UnsignedIntType> wrap(final String identifier, final ToIntFunction<O> source, final ToIntFunction<O> target) {
        final ToIntArrayFunction<O> pair = o -> new int[] { source.applyAsInt(o), target.applyAsInt(o) };
        return wrap(identifier, pair, 2);
    }

    public static <O> PropertyAdapter<O, UnsignedLongType> wrap(final String identifier, final ToLongFunction<O> source, final ToLongFunction<O> target) {
        final ToLongArrayFunction<O> pair = o -> new long[] { source.applyAsLong(o), target.applyAsLong(o) };
        return wrap(identifier, pair, 2);
    }

    public static <O> PropertyAdapter<O, FloatType> wrap(final String identifier, final ToFloatArrayFunction<O> supplier, final int length) {
        return fixedLengthVector(identifier, FloatType::new, supplier, length, (type, data, i) -> type.set(data[i]));
    }

    public static <O> PropertyAdapter<O, DoubleType> wrap(final String identifier, final ToDoubleArrayFunction<O> supplier, final int length) {
        return fixedLengthVector(identifier, DoubleType::new, supplier, length, (type, data, i) -> type.set(data[i]));
    }

    public static <O> PropertyAdapter<O, BoolType> wrap(final String identifier, final ToBooleanArrayFunction<O> supplier, final int length) {
        return fixedLengthVector(identifier, BoolType::new, supplier, length, (type, data, i) -> type.set(data[i]));
    }


    //-------------------------------------------------------------------------
    //  var-length vector
    //-------------------------------------------------------------------------

    public static <O> PropertyAdapter<O, UnsignedByteType> wrap(final String identifier, final ToByteArrayFunction<O> supplier) {
        return varLengthVector(identifier, UnsignedByteType::new, supplier, data -> data.length, (type, data, i) -> type.set(data[i]));
    }

    public static <O> PropertyAdapter<O, UnsignedShortType> wrap(final String identifier, final ToShortArrayFunction<O> supplier) {
        return varLengthVector(identifier, UnsignedShortType::new, supplier, data -> data.length, (type, data, i) -> type.set(data[i]));
    }

    public static <O> PropertyAdapter<O, UnsignedIntType> wrap(final String identifier, final ToIntArrayFunction<O> supplier) {
        return varLengthVector(identifier, UnsignedIntType::new, supplier, data -> data.length, (type, data, i) -> type.set(data[i]));
    }

    public static <O> PropertyAdapter<O, UnsignedLongType> wrap(final String identifier, final ToLongArrayFunction<O> supplier) {
        return varLengthVector(identifier, UnsignedLongType::new, supplier, data -> data.length, (type, data, i) -> type.set(data[i]));
    }

    public static <O> PropertyAdapter<O, FloatType> wrap(final String identifier, final ToFloatArrayFunction<O> supplier) {
        return varLengthVector(identifier, FloatType::new, supplier, data -> data.length, (type, data, i) -> type.set(data[i]));
    }

    public static <O> PropertyAdapter<O, DoubleType> wrap(final String identifier, final ToDoubleArrayFunction<O> supplier) {
        return varLengthVector(identifier, DoubleType::new, supplier, data -> data.length, (type, data, i) -> type.set(data[i]));
    }

    public static <O> PropertyAdapter<O, BoolType> wrap(final String identifier, final ToBooleanArrayFunction<O> supplier) {
        return varLengthVector(identifier, BoolType::new, supplier, data -> data.length, (type, data, i) -> type.set(data[i]));
    }


    //-------------------------------------------------------------------------
    //  boxed scalar (null = missing)
    //-------------------------------------------------------------------------

    /**
     * A scalar property registered through a <em>nullable</em> accessor. A
     * {@code null} return value declares the value missing: the property is
     * written with a {@code missing} mask, and the value slots of the
     * missing elements hold a filler. A property whose accessor never
     * returns {@code null} is written without a mask, exactly like a plain
     * value.
     */
    public static <O> PropertyAdapter<O, UnsignedByteType> wrap(final String identifier, final ToNullableByteFunction<O> supplier) {
        return maybeScalar(identifier, UnsignedByteType::new, (type, missing, obj) -> {
            final Byte value = supplier.apply(obj);
            if (missing.setPresent(value != null))
                type.set(value);
        });
    }

    public static <O> PropertyAdapter<O, UnsignedShortType> wrap(final String identifier, final ToNullableShortFunction<O> supplier) {
        return maybeScalar(identifier, UnsignedShortType::new, (type, missing, obj) -> {
            final Short value = supplier.apply(obj);
            if (missing.setPresent(value != null))
                type.set(value);
        });
    }

    public static <O> PropertyAdapter<O, UnsignedIntType> wrap(final String identifier, final ToNullableIntFunction<O> supplier) {
        return maybeScalar(identifier, UnsignedIntType::new, (type, missing, obj) -> {
            final Integer value = supplier.apply(obj);
            if (missing.setPresent(value != null))
                type.set(value);
        });
    }

    public static <O> PropertyAdapter<O, UnsignedLongType> wrap(final String identifier, final ToNullableLongFunction<O> supplier) {
        return maybeScalar(identifier, UnsignedLongType::new, (type, missing, obj) -> {
            final Long value = supplier.apply(obj);
            if (missing.setPresent(value != null))
                type.set(value);
        });
    }

    public static <O> PropertyAdapter<O, FloatType> wrap(final String identifier, final ToNullableFloatFunction<O> supplier) {
        return maybeScalar(identifier, FloatType::new, (type, missing, obj) -> {
            final Float value = supplier.apply(obj);
            if (missing.setPresent(value != null))
                type.set(value);
        });
    }

    public static <O> PropertyAdapter<O, DoubleType> wrap(final String identifier, final ToNullableDoubleFunction<O> supplier) {
        return maybeScalar(identifier, DoubleType::new, (type, missing, obj) -> {
            final Double value = supplier.apply(obj);
            if (missing.setPresent(value != null))
                type.set(value);
        });
    }

    public static <O> PropertyAdapter<O, BoolType> wrap(final String identifier, final ToNullableBooleanFunction<O> supplier) {
        return maybeScalar(identifier, BoolType::new, (type, missing, obj) -> {
            final Boolean value = supplier.apply(obj);
            if (missing.setPresent(value != null))
                type.set(value);
        });
    }

    public static <O> PropertyAdapter<O, String> wrap(final String identifier, final ToMaybeStringFunction<O> supplier) {
        final ValueRandomAccess<String> ra = new ValueRandomAccess<>("");
        final PropertyRAI<String> values = new PropertyRAI<>(new FinalDimensions(), ra);
        final Missing missing = new Missing();
        return new DefaultPropertyAdapter<>(identifier, true, false, values, missing, obj -> {
            final MaybeString maybe = supplier.apply(obj);
            if (missing.setPresent(maybe.isPresent()))
                ra.setValue(maybe.get());
        });
    }


    //-------------------------------------------------------------------------
    //  var-length nD array (flat data + per-element dimensions)
    //-------------------------------------------------------------------------

    public static <O> PropertyAdapter<O, UnsignedByteType> wrap(final String identifier, final ToByteArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims) {
        return varLengthArray(identifier, UnsignedByteType::new, supplier, dims, numDimensions, (type, data, i) -> type.set(data[i]));
    }

    public static <O> PropertyAdapter<O, UnsignedShortType> wrap(final String identifier, final ToShortArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims) {
        return varLengthArray(identifier, UnsignedShortType::new, supplier, dims, numDimensions, (type, data, i) -> type.set(data[i]));
    }

    public static <O> PropertyAdapter<O, UnsignedIntType> wrap(final String identifier, final ToIntArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims) {
        return varLengthArray(identifier, UnsignedIntType::new, supplier, dims, numDimensions, (type, data, i) -> type.set(data[i]));
    }

    public static <O> PropertyAdapter<O, UnsignedLongType> wrap(final String identifier, final ToLongArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims) {
        return varLengthArray(identifier, UnsignedLongType::new, supplier, dims, numDimensions, (type, data, i) -> type.set(data[i]));
    }

    public static <O> PropertyAdapter<O, FloatType> wrap(final String identifier, final ToFloatArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims) {
        return varLengthArray(identifier, FloatType::new, supplier, dims, numDimensions, (type, data, i) -> type.set(data[i]));
    }

    public static <O> PropertyAdapter<O, DoubleType> wrap(final String identifier, final ToDoubleArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims) {
        return varLengthArray(identifier, DoubleType::new, supplier, dims, numDimensions, (type, data, i) -> type.set(data[i]));
    }

    public static <O> PropertyAdapter<O, BoolType> wrap(final String identifier, final ToBooleanArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims) {
        return varLengthArray(identifier, BoolType::new, supplier, dims, numDimensions, (type, data, i) -> type.set(data[i]));
    }

    /**
     * A fixed-length n-dimensional array property, e.g. the (d, d) covariance
     * matrix of an ellipsoid shape. The data supplier returns the flat array
     * of one element's entry in C order (numpy: last dimension fastest), e.g.
     * the 9 entries of a 3x3 matrix, row-major. The dimensions are the
     * per-element shape in NUMPY order (slowest axis first), and the shape is
     * the same for all elements. Nullable accessors: a null data array means
     * the property is missing for that element.
     */
    public static <O> PropertyAdapter<O, DoubleType> wrap(final String identifier, final ToDoubleArrayFunction<O> supplier, final long[] dimensions) {
        return fixedLengthArray(identifier, DoubleType::new, supplier, dimensions, (type, data, i) -> type.set(data[i]));
    }


    //-------------------------------------------------------------------------
    //  internal
    //-------------------------------------------------------------------------

    @FunctionalInterface
    private interface DataUpdate<O, T> {
        void update(T dataHolder, O obj);
    }

    static <O, T> PropertyAdapter<O, T> scalar(final String identifier, final Supplier<T> typeSupplier, final DataUpdate<O, T> update) {
        final T type = typeSupplier.get();
        final RandomAccess<T> ra = new ScalarRandomAccess<>(type);
        final PropertyRAI<T> values = new PropertyRAI<>(new FinalDimensions(), ra);
        return new DefaultPropertyAdapter<>(identifier, false, false, values, obj -> update.update(type, obj));
    }

    @FunctionalInterface
    private interface MaybeDataUpdate<O, T> {
        void update(T dataHolder, Missing missingHolder, O obj);
    }

    static <O, T> PropertyAdapter<O, T> maybeScalar(final String identifier, final Supplier<T> typeSupplier, final MaybeDataUpdate<O, T> update) {
        final T type = typeSupplier.get();
        final RandomAccess<T> ra = new ScalarRandomAccess<>(type);
        final PropertyRAI<T> values = new PropertyRAI<>(new FinalDimensions(), ra);
        final Missing missing = new Missing();
        return new DefaultPropertyAdapter<>(identifier, true, false, values, missing, obj -> update.update(type, missing, obj));
    }

    @FunctionalInterface
    private interface VectorTypeUpdate<P, T> {
        void update(T type, P data, int i);
    }

    // var-length
    static <O, T, P> PropertyAdapter<O, T> varLengthVector(
            final String identifier,
            final Supplier<T> typeSupplier,
            final Function<O, P> dataSupplier,
            final ToIntFunction<P> lengthSupplier,
            final VectorTypeUpdate<P, T> elementUpdate) {
        final T type = typeSupplier.get();
        final VectorRandomAccess<P, T> ra = new VectorRandomAccess<>(type, elementUpdate);
        final long[] length = new long[1];
        final PropertyRAI<T> values = new PropertyRAI<>(FinalDimensions.wrap(length), ra);
        return new DefaultPropertyAdapter<>(identifier, false, true, values, obj -> {
            final P apply = dataSupplier.apply(obj);
            ra.setData(apply);
            length[0] = lengthSupplier.applyAsInt(apply);
        });
    }

    // fixed-length
    static <O, T, P> PropertyAdapter<O, T> fixedLengthVector(
            final String identifier,
            final Supplier<T> typeSupplier,
            final Function<O, P> dataSupplier,
            final int length,
            final VectorTypeUpdate<P, T> elementUpdate) {
        final T type = typeSupplier.get();
        final VectorRandomAccess<P, T> ra = new VectorRandomAccess<>(type, elementUpdate);
        final PropertyRAI<T> values = new PropertyRAI<>(new FinalDimensions(length), ra);
        final Missing missing = new Missing();
        /*
         * Nullable accessors: a null data array means the property is missing
         * for that element (recorded in the missing mask). The dataset keeps
         * whatever values were harvested for the other elements.
         */
        return new DefaultPropertyAdapter<>(identifier, true, false, values, missing, obj -> {
            final P data = dataSupplier.apply(obj);
            if (missing.setPresent(data != null))
                ra.setData(data);
        });
    }

    // var-length nD array. The data supplier returns the flat array of one
    // element's entry (e.g. X,Y interleaved points of a polygon), and the
    // dims supplier returns that entry's shape in numpy order (slowest axis
    // first, C order — the same order as the geff "values" rows), e.g.
    // {n_points, 2} for a polygon. Internally the dims array is stored in
    // imglib2 order (fastest axis first), so it is reversed upon copy. The
    // rank is fixed for all elements; only the sizes vary.
    static <O, T, P> PropertyAdapter<O, T> varLengthArray(
            final String identifier,
            final Supplier<T> typeSupplier,
            final Function<O, P> dataSupplier,
            final ToLongArrayFunction<O> dimsSupplier,
            final int numDimensions,
            final VectorTypeUpdate<P, T> elementUpdate) {
        final long[] dims = new long[checkNumDimensions(numDimensions)];
        final T type = typeSupplier.get();
        final ArrayRandomAccess<P, T> ra = new ArrayRandomAccess<>(type, elementUpdate, dims);
        final PropertyRAI<T> values = new PropertyRAI<>(FinalDimensions.wrap(dims), ra);
        final Missing missing = new Missing();
        /*
         * Nullable accessors: a null data array means the property is missing
         * for that element (it is recorded in the missing mask, and the
         * values row is zeroed). The dims function is NOT called for missing
         * elements: the caller should not have to handle null there. A
         * zero-length data array means the element is present with an empty
         * entry.
         */
        return new DefaultPropertyAdapter<>(identifier, true, true, values, missing, obj -> {
            final P data = dataSupplier.apply(obj);
            if (missing.setPresent(data != null)) {
                ra.setData(data);
                copyDims(dimsSupplier.apply(obj), dims);
            } else {
                Arrays.fill(dims, 0L);
            }
        });
    }

    private static int checkNumDimensions(final int numDimensions) {
        if (numDimensions < 1)
            throw new IllegalArgumentException(
                    "numDimensions must be >= 1 for n-dimensional var-length properties (got " + numDimensions + "). "
                            + "Use the scalar or vector overloads otherwise.");
        return numDimensions;
    }

	/*
	 * fixed-length nD array. Like varLengthArray, but the per-element shape is
	 * constant: the dimensions are given once, in NUMPY order (slowest axis
	 * first), and every element's entry must be a flat array of exactly
	 * dim0*dim1*... values in C order. Nullable accessors: a null data array
	 * means the property is missing for that element (recorded in the missing
	 * mask). The dims array is NOT modified per element: it is the property's
	 * fixed shape.
	 */
    static <O, T, P> PropertyAdapter<O, T> fixedLengthArray(
            final String identifier,
            final Supplier<T> typeSupplier,
            final Function<O, P> dataSupplier,
            final long[] numpyDims,
            final VectorTypeUpdate<P, T> elementUpdate) {
        final long[] dims = new long[checkNumDimensions(numpyDims.length)];
        copyDims(numpyDims, dims);
        for (final long dim : dims)
            if (dim < 1)
                throw new IllegalArgumentException(
                        "Fixed-length array dimensions must all be >= 1 (got " + java.util.Arrays.toString(numpyDims) + ").");
        final T type = typeSupplier.get();
        final ArrayRandomAccess<P, T> ra = new ArrayRandomAccess<>(type, elementUpdate, dims);
        final PropertyRAI<T> values = new PropertyRAI<>(FinalDimensions.wrap(dims), ra);
        final Missing missing = new Missing();
        return new DefaultPropertyAdapter<>(identifier, true, false, values, missing, obj -> {
            final P data = dataSupplier.apply(obj);
            if (missing.setPresent(data != null))
                ra.setData(data);
        });
    }

    private static void copyDims(final long[] source, final long[] target) {
        if (source.length != target.length)
            throw new IllegalArgumentException(
                    "The dimensions function returned " + source.length + " values, but the property has " + target.length + " dimensions.");
        // source is in numpy order (slowest axis first); target (shared with
        // the values RAI and its RandomAccess) is in imglib2 order (fastest
        // axis first), i.e. the numpy one reversed.
        for (int i = 0; i < target.length; i++)
            target[i] = source[target.length - 1 - i];
    }

    private static final class Missing {
        private boolean missing = false;

        public boolean isMissing() {
            return missing;
        }

        public boolean setPresent(final boolean present) {
            this.missing = !present;
            return present;
        }
    }

    private static class ScalarRandomAccess<T> extends Point implements RandomAccess<T> {
        private final T type;

        ScalarRandomAccess(final T type) {
            super(0);
            this.type = type;
        }

        @Override
        public T get() {
            return type;
        }

        @Override
        public RandomAccess<T> copy() {
            throw new UnsupportedOperationException();
        }
    }

    private static class VectorRandomAccess<P, T> extends Point implements RandomAccess<T> {
        private final T type;
        private final VectorTypeUpdate<P, T> vectorTypeUpdate;
        private P data;

        VectorRandomAccess(final T type, final VectorTypeUpdate<P, T> vectorTypeUpdate) {
            super(1);
            this.type = type;
            this.vectorTypeUpdate = vectorTypeUpdate;
        }

        void setData(final P data) {
            this.data = data;
        }

        @Override
        public T getType() {
            return type;
        }

        @Override
        public T get() {
            vectorTypeUpdate.update(type, data, (int) position[0]);
            return type;
        }

        @Override
        public RandomAccess<T> copy() {
            throw new UnsupportedOperationException();
        }
    }

    /**
     * A {@code RandomAccess} over the flat array of one n-dimensional entry,
     * mapping positions to flat indices with the first dimension fastest
     * (the imglib2 convention — the {@code dims} array is in imglib2 order,
     * see {@link #copyDims}). For an entry whose numpy shape is the dims
     * array reversed, this maps an imglib2 position to the same element as
     * numpy C-order flattening prescribes. The {@code dims} array is shared
     * with the values {@link PropertyRAI}, so the adapter's update closure
     * and the access stay in sync.
     */
    private static class ArrayRandomAccess<P, T> extends Point implements RandomAccess<T> {
        private final T type;
        private final VectorTypeUpdate<P, T> vectorTypeUpdate;
        private final long[] dims;
        private P data;

        ArrayRandomAccess(final T type, final VectorTypeUpdate<P, T> vectorTypeUpdate, final long[] dims) {
            super(dims.length);
            this.type = type;
            this.vectorTypeUpdate = vectorTypeUpdate;
            this.dims = dims;
        }

        void setData(final P data) {
            this.data = data;
        }

        @Override
        public T getType() {
            return type;
        }

        @Override
        public T get() {
            final long index = (dims.length == 1)
                    ? position[0]
                    : IntervalIndexer.positionToIndex(position, dims);
            vectorTypeUpdate.update(type, data, (int) index);
            return type;
        }

        @Override
        public RandomAccess<T> copy() {
            throw new UnsupportedOperationException();
        }
    }

    private static class ValueRandomAccess<T> extends Point implements RandomAccess<T> {
        private final T type;
        private T value;

        ValueRandomAccess(final T type) {
            super(0);
            this.type = type;
        }

        @Override
        public T getType() {
            return type;
        }

        @Override
        public T get() {
            return value;
        }

        @Override
        public RandomAccess<T> copy() {
            throw new UnsupportedOperationException();
        }

        void setValue(final T value) {
            this.value = value;
        }
    }

    private static class DefaultPropertyAdapter<O, T> implements PropertyAdapter<O, T> {

        private final String identifier;
        private final boolean isOptional;
        private final boolean isVarLength;
        private final RandomAccessibleInterval<T> values;
        private final Missing missing;
        private final Consumer<O> update;

        DefaultPropertyAdapter(
                final String identifier,
                final boolean isOptional,
                final boolean isVarLength,
                final RandomAccessibleInterval<T> values,
                final Consumer<O> update) {
            this(identifier, isOptional, isVarLength, values, new Missing(), update);
        }

        DefaultPropertyAdapter(
                final String identifier,
                final boolean isOptional,
                final boolean isVarLength,
                final RandomAccessibleInterval<T> values,
                final Missing missing,
                final Consumer<O> update) {
            this.identifier = identifier;
            this.isVarLength = isVarLength;
            this.values = values;
            this.missing = missing;
            this.isOptional = isOptional;
            this.update = update;
        }

        @Override
        public PropertyAdapter<O, T> adapt(final O obj) {
            update.accept(obj);
            return this;
        }

        @Override
        public String identifier() {
            return identifier;
        }

        @Override
        public boolean isVarlength() {
            return isVarLength;
        }

        @Override
        public boolean isOptional() {
            return isOptional;
        }

        @Override
        public long numElements() {
            throw new UnsupportedOperationException();
        }

        @Override
        public ElementIndex elementIndex() {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean isMissing() {
            return missing.isMissing();
        }

        @Override
        public RandomAccessibleInterval<T> values() {
            return values;
        }

        @Override
        public void set(final GeffProperty<T> property) {
            throw new UnsupportedOperationException();
        }

        @Override
        public String toString() {
            return GeffProperty.toString(this);
        }
    }
}
