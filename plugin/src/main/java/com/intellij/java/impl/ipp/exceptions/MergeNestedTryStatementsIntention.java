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
public class MergeNestedTryStatementsIntention extends Intention {
    @Override
    public String getId() {
        return "java.MergeNestedTryStatementsIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupOther()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.mergeNestedTryStatementsDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.mergeNestedTryStatementsBefore(),
            JavaIntentionLocalize.mergeNestedTryStatementsAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.mergeNestedTryStatementsIntentionName();
    }

    @Override
    protected PsiElementPredicate getElementPredicate() {
        return new NestedTryStatementsPredicate();
    }

    @Override
    protected void processIntention(PsiElement element) throws IncorrectOperationException {
        PsiTryStatement tryStatement1 = (PsiTryStatement) element.getParent();
        StringBuilder newTryStatement = new StringBuilder("try ");
        PsiResourceList list1 = tryStatement1.getResourceList();
        boolean semicolon = false;
        boolean resourceList = false;
        if (list1 != null) {
            resourceList = true;
            newTryStatement.append('(');
            List<PsiResourceVariable> variables1 = list1.getResourceVariables();
            for (PsiResourceVariable variable : variables1) {
                if (semicolon) {
                    newTryStatement.append(';');
                }
                else {
                    semicolon = true;
                }
                newTryStatement.append(variable.getText());
            }
        }
        PsiCodeBlock tryBlock1 = tryStatement1.getTryBlock();
        if (tryBlock1 == null) {
            return;
        }
        PsiStatement[] statements = tryBlock1.getStatements();
        if (statements.length != 1) {
            return;
        }
        PsiTryStatement tryStatement2 = (PsiTryStatement) statements[0];
        PsiResourceList list2 = tryStatement2.getResourceList();
        if (list2 != null) {
            if (!resourceList) {
                newTryStatement.append('(');
            }
            resourceList = true;
            List<PsiResourceVariable> variables2 = list2.getResourceVariables();
            for (PsiResourceVariable variable : variables2) {
                if (semicolon) {
                    newTryStatement.append(';');
                }
                else {
                    semicolon = true;
                }
                newTryStatement.append(variable.getText());
            }
        }
        if (resourceList) {
            newTryStatement.append(")");
        }
        PsiCodeBlock tryBlock2 = tryStatement2.getTryBlock();
        if (tryBlock2 == null) {
            return;
        }
        newTryStatement.append(tryBlock2.getText());
        PsiCatchSection[] catchSections2 = tryStatement2.getCatchSections();
        for (PsiCatchSection section : catchSections2) {
            newTryStatement.append(section.getText());
        }
        PsiCatchSection[] catchSections1 = tryStatement1.getCatchSections();
        for (PsiCatchSection section : catchSections1) {
            newTryStatement.append(section.getText());
        }
        PsiElementFactory factory = JavaPsiFacade.getElementFactory(element.getProject());
        PsiStatement newStatement = factory.createStatementFromText(newTryStatement.toString(), element);
        tryStatement1.replace(newStatement);
    }
}
