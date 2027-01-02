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

/*
 * (c) 2012 Desert Island BV
 * created: 14 08 2012
 */
package com.intellij.java.impl.ipp.decls;

import com.intellij.java.impl.ipp.base.MutablyNamedIntention;
import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;

import java.util.List;

/**
 * @author Bas Leijdekkers
 */
@ExtensionImpl
public class ChangeVariableTypeToRhsTypeIntention extends MutablyNamedIntention {
    @Override
    public String getId() {
        return "java.ChangeVariableTypeToRhsTypeIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupDeclaration()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.changeVariableTypeToRhsTypeDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.changeVariableTypeToRhsTypeBefore(),
            JavaIntentionLocalize.changeVariableTypeToRhsTypeAfter()
        ));
    }

    @Override
    protected PsiElementPredicate getElementPredicate() {
        return new ChangeVariableTypeToRhsTypePredicate();
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.changeVariableTypeToRhsTypeIntentionFamilyName();
    }

    @Override
    protected LocalizeValue getTextForElement(PsiElement element) {
        PsiVariable variable = (PsiVariable) element.getParent();
        PsiExpression initializer = variable.getInitializer();
        assert initializer != null;
        PsiType type = initializer.getType();
        assert type != null;
        return IntentionPowerPackLocalize.changeVariableTypeToRhsTypeIntentionName(variable.getName(), type.getPresentableText());
    }

    @Override
    protected void processIntention(PsiElement element) throws IncorrectOperationException {
        PsiElement parent = element.getParent();
        if (!(parent instanceof PsiVariable)) {
            return;
        }
        PsiVariable variable = (PsiVariable) parent;
        PsiExpression initializer = variable.getInitializer();
        if (initializer == null) {
            return;
        }
        PsiType type = initializer.getType();
        if (type == null) {
            return;
        }
        PsiElementFactory factory = JavaPsiFacade.getElementFactory(element.getProject());
        PsiTypeElement typeElement = factory.createTypeElement(type);
        PsiTypeElement variableTypeElement = variable.getTypeElement();
        if (variableTypeElement == null) {
            return;
        }
        variableTypeElement.replace(typeElement);
    }
}
