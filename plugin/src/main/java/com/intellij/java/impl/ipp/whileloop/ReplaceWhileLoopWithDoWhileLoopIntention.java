/*
 * Copyright 2006-2007 Bas Leijdekkers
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
package com.intellij.java.impl.ipp.whileloop;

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
public class ReplaceWhileLoopWithDoWhileLoopIntention extends Intention {
    @Override
    public String getId() {
        return "java.ReplaceWhileLoopWithDoWhileLoopIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupControlFlow()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.replaceWhileLoopWithDoWhileLoopDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.replaceWhileLoopWithDoWhileLoopBefore(),
            JavaIntentionLocalize.replaceWhileLoopWithDoWhileLoopAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.replaceWhileLoopWithDoWhileLoopIntentionName();
    }

    protected PsiElementPredicate getElementPredicate() {
        return new WhileLoopPredicate();
    }

    protected void processIntention(PsiElement element)
        throws IncorrectOperationException {
        PsiWhileStatement whileStatement =
            (PsiWhileStatement) element.getParent();
        if (whileStatement == null) {
            return;
        }
        PsiStatement body = whileStatement.getBody();
        StringBuilder doWhileStatementText = new StringBuilder("if(");
        PsiExpression condition = whileStatement.getCondition();
        if (condition != null) {
            doWhileStatementText.append(condition.getText());
        }
        doWhileStatementText.append(") {\n");
        if (body instanceof PsiBlockStatement) {
            doWhileStatementText.append("do {");
            PsiBlockStatement blockStatement = (PsiBlockStatement) body;
            PsiCodeBlock codeBlock = blockStatement.getCodeBlock();
            PsiElement[] children = codeBlock.getChildren();
            if (children.length > 2) {
                for (int i = 1; i < children.length - 1; i++) {
                    PsiElement child = children[i];
                    doWhileStatementText.append(child.getText());
                }
            }
            doWhileStatementText.append('}');
        }
        else if (body != null) {
            doWhileStatementText.append(body.getText());
        }
        doWhileStatementText.append("while(");
        if (condition != null) {
            doWhileStatementText.append(condition.getText());
        }
        doWhileStatementText.append(");\n}");
        replaceStatement(doWhileStatementText.toString(), whileStatement);
    }
}
