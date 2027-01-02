/*
 * Copyright 2003-2012 Dave Griffith, Bas Leijdekkers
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
package com.intellij.java.impl.ipp.forloop;

import com.intellij.java.analysis.codeInspection.ParenthesesUtils;
import com.intellij.java.impl.ipp.base.Intention;
import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.impl.psi.codeStyle.JavaCodeStyle;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.codeStyle.property.CodeStyleValues;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;

import java.util.List;

@ExtensionImpl
public class ReplaceForEachLoopWithIteratorForLoopIntention extends Intention {
    @Override
    public String getId() {
        return "java.ReplaceForEachLoopWithIteratorForLoopIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupControlFlow()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.replaceForEachLoopWithIteratorForLoopDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.replaceForEachLoopWithIteratorForLoopBefore(),
            JavaIntentionLocalize.replaceForEachLoopWithIteratorForLoopAfter()
        ));
    }

    @Override
    public PsiElementPredicate getElementPredicate() {
        return new IterableForEachLoopPredicate();
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.replaceForEachLoopWithIndexedForLoopIntentionName();
    }

    @Override
    public void processIntention(PsiElement element) throws IncorrectOperationException {
        PsiForeachStatement statement = (PsiForeachStatement) element.getParent();
        if (statement == null) {
            return;
        }
        PsiExpression iteratedValue = statement.getIteratedValue();
        if (iteratedValue == null) {
            return;
        }
        PsiType iteratedValueType = iteratedValue.getType();
        if (!(iteratedValueType instanceof PsiClassType)) {
            return;
        }
        StringBuilder methodCall = new StringBuilder();
        if (ParenthesesUtils.getPrecedence(iteratedValue) > ParenthesesUtils.METHOD_CALL_PRECEDENCE) {
            methodCall.append('(').append(iteratedValue.getText()).append(')');
        }
        else {
            methodCall.append(iteratedValue.getText());
        }
        methodCall.append(".iterator()");
        Project project = statement.getProject();
        PsiElementFactory factory = JavaPsiFacade.getInstance(project).getElementFactory();
        PsiExpression iteratorCall = factory.createExpressionFromText(methodCall.toString(), iteratedValue);
        PsiType variableType = GenericsUtil.getVariableTypeByExpressionType(iteratorCall.getType());
        if (variableType == null) {
            return;
        }
        StringBuilder newStatement = new StringBuilder();
        newStatement.append("for(").append(variableType.getCanonicalText()).append(' ');
        JavaCodeStyleManager codeStyleManager = JavaCodeStyleManager.getInstance(project);
        String iterator = codeStyleManager.suggestUniqueVariableName("iterator", statement, true);
        newStatement.append(iterator).append("=").append(iteratorCall.getText()).append(';');
        newStatement.append(iterator).append(".hasNext();) {");
        CodeStyleValues codeStyleSettings = JavaCodeStyle.of(statement);
        if (codeStyleSettings.get(JavaCodeStyle.GENERATE_FINAL_LOCALS)) {
            newStatement.append("final ");
        }
        PsiParameter iterationParameter = statement.getIterationParameter();
        PsiType parameterType = iterationParameter.getType();
        String typeText = parameterType.getCanonicalText();
        newStatement.append(typeText).append(' ').append(iterationParameter.getName()).append(" = ").append(iterator).append(".next();");
        PsiStatement body = statement.getBody();
        if (body == null) {
            return;
        }
        if (body instanceof PsiBlockStatement) {
            PsiCodeBlock block = ((PsiBlockStatement) body).getCodeBlock();
            PsiElement[] children = block.getChildren();
            for (int i = 1; i < children.length - 1; i++) {
                //skip the braces
                newStatement.append(children[i].getText());
            }
        }
        else {
            newStatement.append(body.getText());
        }
        newStatement.append('}');
        replaceStatementAndShorten(newStatement.toString(), statement);
    }
}