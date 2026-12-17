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

import net.imglib2.RandomAccessibleInterval;

class RenamedProperty<T> implements GeffProperty<T> {

    private final GeffProperty<T> parent;
    private final String identifier;

    RenamedProperty(final GeffProperty<T> parent, final String identifier) {
        this.parent = parent;
        this.identifier = identifier;
    }

    @Override
    public String identifier() {
        return identifier;
    }

    @Override
    public boolean isVarlength() {
        return parent.isVarlength();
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
    public RandomAccessibleInterval<T> values() {
        return parent.values();
    }

    @Override
    public void set(GeffProperty<T> property) {
        throw new UnsupportedOperationException("ConvertedProperty is read-only");
    }

    @Override
    public String toString() {
        return GeffProperty.toString(this);
    }
}
