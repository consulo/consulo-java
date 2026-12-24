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
package com.intellij.java.impl.codeInspection;

import consulo.language.editor.intention.preview.IntentionPreviewUtils;
import consulo.navigation.NavigationRunner;
import com.intellij.java.analysis.impl.refactoring.util.LambdaRefactoringUtil;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.PsiTypesUtil;
import com.intellij.java.language.psi.util.PsiUtil;
import com.intellij.java.analysis.codeInspection.ParenthesesUtils;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.fileEditor.SelectInEditorManager;
import consulo.java.analysis.impl.localize.JavaInspectionsLocalize;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.navigation.Navigatable;
import consulo.project.Project;
import consulo.util.collection.ArrayUtil;
import consulo.util.lang.ObjectUtil;

/**
 * @author Danila Ponomarenko
 */
public class ReplaceWithTernaryOperatorFix implements LocalQuickFix {
    private final String myText;

    @Override
    public LocalizeValue getName() {
        return InspectionLocalize.inspectionReplaceTernaryQuickfix(myText);
    }

    public ReplaceWithTernaryOperatorFix(PsiExpression expressionToAssert) {
        myText = ParenthesesUtils.getText(expressionToAssert, ParenthesesUtils.BINARY_AND_PRECEDENCE);
    }

    @Override
    @RequiredWriteAction
    public void applyFix(Project project, ProblemDescriptor descriptor) {
        PsiElement element = descriptor.getPsiElement();
        while (true) {
            PsiElement parent = element.getParent();
            if (parent instanceof PsiReferenceExpression || parent instanceof PsiMethodCallExpression) {
                element = parent;
            }
            else {
                break;
            }
        }
        if (!(element instanceof PsiExpression)) {
            return;
        }
        PsiExpression expression = (PsiExpression) element;

        PsiFile file = expression.getContainingFile();
        PsiConditionalExpression conditionalExpression =
            replaceWithConditionalExpression(project, myText + "!=null", expression, suggestDefaultValue(expression));

        selectElseBranch(file, conditionalExpression);
    }

    @RequiredReadAction
    static void selectElseBranch(PsiFile file, PsiConditionalExpression conditionalExpression) {
        if (IntentionPreviewUtils.isPreviewElement(file)) {
            return;
        }
        PsiExpression elseExpression = conditionalExpression.getElseExpression();
        if (elseExpression != null) {
            NavigationRunner.navigate(file.getProject(), (Navigatable) elseExpression, true);
            SelectInEditorManager.getInstance(file.getProject()).selectInEditor(
                file.getVirtualFile(),
                elseExpression.getTextRange().getStartOffset(),
                elseExpression.getTextRange().getEndOffset(),
                false,
                true
            );
        }
    }

    @RequiredReadAction
    static PsiConditionalExpression replaceWithConditionalExpression(
        Project project,
        String condition,
        PsiExpression expression,
        String defaultValue
    ) {
        PsiElementFactory factory = JavaPsiFacade.getInstance(project).getElementFactory();

        PsiElement parent = expression.getParent();
        PsiConditionalExpression conditionalExpression = (PsiConditionalExpression) factory.createExpressionFromText(
            condition + " ? " + expression.getText() + " : " + defaultValue,
            parent
        );

        CodeStyleManager codeStyleManager = CodeStyleManager.getInstance(project);
        return (PsiConditionalExpression) expression.replace(codeStyleManager.reformat(conditionalExpression));
    }

    @RequiredReadAction
    public static boolean isAvailable(PsiExpression qualifier, PsiExpression expression) {
        return qualifier.isValid() && qualifier.getText() != null && !(expression.getParent() instanceof PsiExpressionStatement)
            && !PsiUtil.isAccessedForWriting(expression);

    }

    private static String suggestDefaultValue(PsiExpression expression) {
        PsiType type = expression.getType();
        return PsiTypesUtil.getDefaultValueOfType(type);
    }

    public static class ReplaceMethodRefWithTernaryOperatorFix implements LocalQuickFix {
        @Override
        public LocalizeValue getName() {
            return JavaInspectionsLocalize.inspectionReplaceMethodrefTernaryQuickfix();
        }

        @Override
        @RequiredWriteAction
        public void applyFix(Project project, ProblemDescriptor descriptor) {
            PsiMethodReferenceExpression element = ObjectUtil.tryCast(descriptor.getPsiElement(), PsiMethodReferenceExpression.class);
            if (element == null) {
                return;
            }
            PsiLambdaExpression lambda = LambdaRefactoringUtil.convertMethodReferenceToLambda(element, false, true);
            if (lambda == null) {
                return;
            }
            PsiExpression expression = LambdaUtil.extractSingleExpressionFromBody(lambda.getBody());
            if (expression == null) {
                return;
            }
            PsiParameter parameter = ArrayUtil.getFirstElement(lambda.getParameterList().getParameters());
            if (parameter == null) {
                return;
            }
            String text = parameter.getName();
            PsiFile file = expression.getContainingFile();
            PsiConditionalExpression conditionalExpression =
                replaceWithConditionalExpression(project, text + "!=null", expression, suggestDefaultValue(expression));

            selectElseBranch(file, conditionalExpression);
        }
    }
}
