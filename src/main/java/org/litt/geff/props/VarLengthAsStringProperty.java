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

import net.imglib2.FinalDimensions;
import net.imglib2.Point;
import net.imglib2.RandomAccess;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.type.numeric.integer.UnsignedByteType;

import java.nio.charset.StandardCharsets;

public class VarLengthAsStringProperty implements GeffProperty<String> {

    private final GeffProperty<UnsignedByteType> parent;
    private final PropertyRAI<String> values;

    public VarLengthAsStringProperty(final GeffProperty<UnsignedByteType> parent) {

        assert parent.isVarlength();
        assert parent.numDimensions() == 1;

        this.parent = parent;
        values = new PropertyRAI<>(new FinalDimensions(), new RA());
    }

    @Override
    public String identifier() {
        return parent.identifier();
    }

    @Override
    public boolean isVarlength() {
        return false;
    }

    @Override
    public boolean isOptional() {
        return parent.isOptional();
    }

    @Override
    public long numElements() {
        return parent.numElements();
    }

    @Override
    public ElementIndex elementIndex() {
        return parent.elementIndex();
    }

    @Override
    public boolean isMissing() {
        return parent.isMissing();
    }

    @Override
    public RandomAccessibleInterval<String> values() {
        return values;
    }

    @Override
    public void set(GeffProperty<String> property) {
        throw new UnsupportedOperationException("VarLengthAsStringProperty is read-only");
    }

    @Override
    public String toString() {
        return GeffProperty.toString(this);
    }

    private class RA extends Point implements RandomAccess<String> {

        private final RandomAccess<UnsignedByteType> a;

        RA() {
            super(0);
            a = parent.values().randomAccess().copy();
        }

        @Override
        public String getType() {
            return "";
        }

        @Override
        public String get() {
            final int len = (int) parent.values().dimension(0);
            byte[] data = new byte[len];
            a.setPosition(0, 0);
            for (int j = 0; j < len; j++) {
                data[j] = a.get().getByte();
                a.fwd(0);
            }
            return new String(data, StandardCharsets.UTF_8);
        }

        @Override
        public RandomAccess<String> copy() {
            return new RA();
        }
    }
}
