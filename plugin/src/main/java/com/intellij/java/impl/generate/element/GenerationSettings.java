/*
 * Copyright 2013-2026 consulo.io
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
package com.intellij.java.impl.generate.element;

import com.intellij.java.impl.psi.codeStyle.JavaCodeStyle;
import consulo.language.codeStyle.property.CodeStyleValues;

/**
 * The code style options which templates of generated code ask for as {@code $settings}.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
public class GenerationSettings {
    private final CodeStyleValues myValues;

    public GenerationSettings(CodeStyleValues values) {
        myValues = values;
    }

    /**
     * {@code $settings.generateFinalLocals}
     */
    public boolean isGenerateFinalLocals() {
        return myValues.get(JavaCodeStyle.GENERATE_FINAL_LOCALS);
    }

    /**
     * {@code $settings.generateFinalParameters}
     */
    public boolean isGenerateFinalParameters() {
        return myValues.get(JavaCodeStyle.GENERATE_FINAL_PARAMETERS);
    }

    String getLocalVariableNamePrefix() {
        return myValues.get(JavaCodeStyle.LOCAL_VARIABLE_NAME_PREFIX);
    }
}
