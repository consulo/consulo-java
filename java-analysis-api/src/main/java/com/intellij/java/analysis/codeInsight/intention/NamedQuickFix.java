/*
 * Copyright 2013-2027 consulo.io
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
package com.intellij.java.analysis.codeInsight.intention;

import consulo.language.editor.inspection.LocalQuickFix;
import consulo.localize.LocalizeValue;

/**
 * A fix whose name is known only after it is checked that it can be applied.
 *
 * @author VISTALL
 * @since 2027-01-02
 */
public abstract class NamedQuickFix implements LocalQuickFix {
    private LocalizeValue myText = LocalizeValue.empty();

    @Override
    public LocalizeValue getName() {
        return myText;
    }

    protected void setText(LocalizeValue text) {
        myText = text;
    }

    @Override
    public String toString() {
        return getName().get();
    }
}
