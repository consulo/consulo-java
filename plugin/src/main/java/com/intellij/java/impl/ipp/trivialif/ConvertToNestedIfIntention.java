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
package com.intellij.java.impl.ipp.trivialif;

import com.intellij.java.analysis.codeInspection.ParenthesesUtils;
import com.intellij.java.impl.ipp.base.Intention;
import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.impl.ipp.psiutils.ErrorUtil;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.ast.IElementType;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * @author anna
 * Date: 2/2/12
 */
@ExtensionImpl
public class ConvertToNestedIfIntention extends Intention {
    @Override
    public String getId() {
        return "java.ConvertToNestedIfIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupBoolean()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.convertToNestedIfDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.convertToNestedIfBefore(),
            JavaIntentionLocalize.convertToNestedIfAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.convertToNestedIfIntentionName();
    }

    @Override
    public PsiElementPredicate getElementPredicate() {
        return new PsiElementPredicate() {

            public boolean satisfiedBy(PsiElement element) {
                if (!(element instanceof PsiReturnStatement)) {
                    return false;
                }
                PsiReturnStatement returnStatement = (PsiReturnStatement) element;
                PsiExpression returnValue = ParenthesesUtils.stripParentheses(returnStatement.getReturnValue());
                if (!(returnValue instanceof PsiPolyadicExpression)) {
                    return false;
                }
                PsiPolyadicExpression polyadicExpression = (PsiPolyadicExpression) returnValue;
                IElementType tokenType = polyadicExpression.getOperationTokenType();
                return tokenType == JavaTokenType.ANDAND || tokenType == JavaTokenType.OROR;
            }
        };
    }

    @Override
    public void processIntention(PsiElement element) {
        PsiReturnStatement returnStatement = (PsiReturnStatement) element;
        PsiExpression returnValue = returnStatement.getReturnValue();
        if (returnValue == null || ErrorUtil.containsDeepError(returnValue)) {
            return;
        }
        String newStatementText = buildIf(returnValue, new StringBuilder()).toString();
        Project project = returnStatement.getProject();
        PsiElementFactory elementFactory = JavaPsiFacade.getInstance(project).getElementFactory();
        PsiBlockStatement blockStatement = (PsiBlockStatement) elementFactory.createStatementFromText("{" + newStatementText + "}", returnStatement);
        PsiElement parent = returnStatement.getParent();
        for (PsiStatement st : blockStatement.getCodeBlock().getStatements()) {
            CodeStyleManager.getInstance(project).reformat(parent.addBefore(st, returnStatement));
        }
        replaceStatement("return false;", returnStatement);
    }

    private static StringBuilder buildIf(@Nullable PsiExpression expression, StringBuilder out) {
        if (expression instanceof PsiPolyadicExpression) {
            PsiPolyadicExpression polyadicExpression = (PsiPolyadicExpression) expression;
            PsiExpression[] operands = polyadicExpression.getOperands();
            IElementType tokenType = polyadicExpression.getOperationTokenType();
            if (JavaTokenType.ANDAND.equals(tokenType)) {
                for (PsiExpression operand : operands) {
                    buildIf(operand, out);
                }
                if (!StringUtil.endsWith(out, "return true;")) {
                    out.append("return true;");
                }
                return out;
            }
            else if (JavaTokenType.OROR.equals(tokenType)) {
                for (PsiExpression operand : operands) {
                    buildIf(operand, out);
                    if (!StringUtil.endsWith(out, "return true;")) {
                        out.append("return true;");
                    }
                }
                return out;
            }
        }
        else if (expression instanceof PsiParenthesizedExpression) {
            PsiParenthesizedExpression parenthesizedExpression = (PsiParenthesizedExpression) expression;
            buildIf(parenthesizedExpression.getExpression(), out);
            return out;
        }
        if (expression != null) {
            out.append("if(").append(expression.getText()).append(")");
        }
        return out;
    }
}
