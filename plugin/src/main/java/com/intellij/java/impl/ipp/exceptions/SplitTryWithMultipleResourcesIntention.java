/*
 * Copyright 2000-2013 JetBrains s.r.o.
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
package com.intellij.java.impl.ipp.exceptions;

import com.intellij.java.impl.ipp.base.Intention;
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
public class SplitTryWithMultipleResourcesIntention extends Intention {
    @Override
    public String getId() {
        return "java.SplitTryWithMultipleResourcesIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupOther()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.splitTryWithMultipleResourcesDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.splitTryWithMultipleResourcesBefore(),
            JavaIntentionLocalize.splitTryWithMultipleResourcesAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.splitTryWithMultipleResourcesIntentionName();
    }

    @Override
    protected PsiElementPredicate getElementPredicate() {
        return new TryWithMultipleResourcesPredicate();
    }

    @Override
    protected void processIntention(PsiElement element) throws IncorrectOperationException {
        PsiTryStatement tryStatement = (PsiTryStatement) element.getParent();
        PsiResourceList resourceList = tryStatement.getResourceList();
        if (resourceList == null) {
            return;
        }
        StringBuilder newTryStatementText = new StringBuilder();
        List<PsiResourceVariable> variables = resourceList.getResourceVariables();
        boolean braces = false;
        for (PsiResourceVariable variable : variables) {
            if (braces) {
                newTryStatementText.append("{\n");
            }
            else {
                braces = true;
            }
            newTryStatementText.append("try (").append(variable.getText()).append(")");
        }
        PsiCodeBlock tryBlock = tryStatement.getTryBlock();
        if (tryBlock == null) {
            return;
        }
        newTryStatementText.append(tryBlock.getText());
        for (int i = 1; i < variables.size(); i++) {
            newTryStatementText.append("\n}");
        }
        PsiCatchSection[] catchSections = tryStatement.getCatchSections();
        for (PsiCatchSection catchSection : catchSections) {
            newTryStatementText.append(catchSection.getText());
        }
        replaceStatement(newTryStatementText.toString(), tryStatement);
    }
}
