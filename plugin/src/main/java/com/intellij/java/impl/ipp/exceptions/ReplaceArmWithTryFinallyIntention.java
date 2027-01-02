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

@ExtensionImpl
public class ReplaceArmWithTryFinallyIntention extends Intention {
    @Override
    public String getId() {
        return "java.ReplaceArmWithTryFinallyIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupOther()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.replaceArmWithTryFinallyDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.replaceArmWithTryFinallyBefore(),
            JavaIntentionLocalize.replaceArmWithTryFinallyAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.replaceArmWithTryFinallyIntentionName();
    }

    @Override
    protected PsiElementPredicate getElementPredicate() {
        return new AutomaticResourceManagementPredicate();
    }

    @Override
    protected void processIntention(PsiElement element)
        throws IncorrectOperationException {
        PsiJavaToken token = (PsiJavaToken) element;
        PsiTryStatement tryStatement =
            (PsiTryStatement) token.getParent();
        if (tryStatement == null) {
            return;
        }
        boolean replaceAll = tryStatement.getCatchBlocks().length == 0;
        PsiResourceList resourceList = tryStatement.getResourceList();
        if (resourceList == null) {
            return;
        }
        List<PsiResourceVariable> resourceVariables =
            resourceList.getResourceVariables();
        StringBuilder newTryStatement = new StringBuilder("{");
        for (PsiResourceVariable resourceVariable : resourceVariables) {
            newTryStatement.append(resourceVariable.getText());
            newTryStatement.append(";\ntry {");
        }
        PsiCodeBlock tryBlock = tryStatement.getTryBlock();
        if (tryBlock == null) {
            return;
        }
        PsiElement[] children = tryBlock.getChildren();
        for (int i = 1; i < children.length - 1; i++) {
            PsiElement child = children[i];
            newTryStatement.append(child.getText());
        }
        int resourceVariablesSize = resourceVariables.size();
        for (int i = resourceVariablesSize - 1; i >= 0; i--) {
            PsiResourceVariable resourceVariable =
                resourceVariables.get(i);
            newTryStatement.append("} finally {\n");
            newTryStatement.append(resourceVariable.getName());
            newTryStatement.append(".close();\n}");
        }
        newTryStatement.append('}');
        PsiElementFactory factory =
            JavaPsiFacade.getElementFactory(element.getProject());
        PsiCodeBlock newCodeBlock =
            factory.createCodeBlockFromText(
                newTryStatement.toString(), element);
        if (replaceAll) {
            for (PsiStatement newStatement : newCodeBlock.getStatements()) {
                tryStatement.getParent().addBefore(newStatement,
                    tryStatement);
            }
            tryStatement.delete();
        }
        else {
            resourceList.delete();
            tryBlock.replace(newCodeBlock);
        }
    }
}
