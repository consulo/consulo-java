/*
 * Copyright 2000-2012 JetBrains s.r.o.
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

package com.intellij.java.impl.ipp.modifiers;

import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.PsiModifier;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.editor.intention.IntentionExample;
import consulo.localize.LocalizeValue;

import java.util.List;

/**
 * @author Bas Leijdekkers
 */
@ExtensionImpl
public class MakePackagePrivateIntention extends ModifierIntention {
    @Override
    public String getId() {
        return "java.MakePackagePrivateIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupModifiers()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.makePackagePrivateDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.makePackagePrivateBefore(),
            JavaIntentionLocalize.makePackagePrivateAfter()
        ));
    }

    @Override
    protected String getModifier() {
        return PsiModifier.PACKAGE_LOCAL;
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.makePackagePrivateIntentionName();
    }
}
