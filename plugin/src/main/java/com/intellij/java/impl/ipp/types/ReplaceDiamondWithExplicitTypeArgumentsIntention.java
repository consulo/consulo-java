/*
 * Copyright 2011 Bas Leijdekkers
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
package com.intellij.java.impl.ipp.types;

import com.intellij.java.impl.ipp.base.Intention;
import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.impl.psi.impl.PsiDiamondTypeUtil;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;

import java.util.List;

@ExtensionImpl
public class ReplaceDiamondWithExplicitTypeArgumentsIntention extends Intention {
    @Override
    public String getId() {
        return "java.ReplaceDiamondWithExplicitTypeArgumentsIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupDeclaration()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.replaceDiamondWithExplicitTypeArgumentsDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.replaceDiamondWithExplicitTypeArgumentsBefore(),
            JavaIntentionLocalize.replaceDiamondWithExplicitTypeArgumentsAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.replaceDiamondWithExplicitTypeArgumentsIntentionName();
    }

    @Override
    protected PsiElementPredicate getElementPredicate() {
        return new DiamondTypePredicate();
    }

    @Override
    protected void processIntention(PsiElement element)
        throws IncorrectOperationException {
        PsiDiamondTypeUtil.replaceDiamondWithExplicitTypes(element);
    }
}
