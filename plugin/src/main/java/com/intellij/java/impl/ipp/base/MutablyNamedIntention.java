/*
 * Copyright 2003-2010 Dave Griffith, Bas Leijdekkers
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.intellij.java.impl.ipp.base;

import consulo.annotation.access.RequiredReadAction;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import org.jspecify.annotations.Nullable;

/**
 * An intention whose fix has a name which depends on the element.
 */
public abstract class MutablyNamedIntention extends Intention {
    /**
     * @return the name of the fix, empty if it is not offered
     */
    protected abstract LocalizeValue getTextForElement(PsiElement element);

    @Override
    @RequiredReadAction
    protected final @Nullable LocalizeValue getFixName(PsiElement element) {
        LocalizeValue text = getTextForElement(element);
        return text.isEmpty() ? null : text;
    }
}
