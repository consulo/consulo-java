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
package com.intellij.java.impl.ipp.braces;

import com.intellij.java.impl.ipp.base.MutablyNamedIntention;
import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.PsiArrayInitializerExpression;
import com.intellij.java.language.psi.PsiType;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;

import java.util.List;

@ExtensionImpl
public class AddArrayCreationExpressionIntention extends MutablyNamedIntention {
    @Override
    public String getId() {
        return "java.AddArrayCreationExpressionIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupDeclaration()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.addArrayCreationExpressionDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.addArrayCreationExpressionBefore(),
            JavaIntentionLocalize.addArrayCreationExpressionAfter()
        ));
    }

    @Override
    protected PsiElementPredicate getElementPredicate() {
        return new ArrayCreationExpressionPredicate();
    }

    @Override
    protected LocalizeValue getTextForElement(PsiElement element) {
        PsiArrayInitializerExpression arrayInitializerExpression =
            (PsiArrayInitializerExpression) element;
        PsiType type = arrayInitializerExpression.getType();
        assert type != null;
        return IntentionPowerPackLocalize.addArrayCreationExpressionIntentionName(type.getPresentableText());
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.addArrayCreationExpressionIntentionFamilyName();
    }

    @Override
    protected void processIntention(PsiElement element)
        throws IncorrectOperationException {
        PsiArrayInitializerExpression arrayInitializerExpression =
            (PsiArrayInitializerExpression) element;
        PsiType type = arrayInitializerExpression.getType();
        if (type == null) {
            return;
        }
        String typeText = type.getCanonicalText();
        String newExpressionText =
            "new " + typeText + arrayInitializerExpression.getText();
        replaceExpression(newExpressionText, arrayInitializerExpression);
    }
}
