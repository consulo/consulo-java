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
package com.intellij.java.impl.ipp.base;

import com.intellij.java.analysis.codeInspection.ParenthesesUtils;
import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.siyeh.ig.psiutils.BoolUtils;
import com.siyeh.ig.psiutils.ComparisonUtils;
import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.language.Language;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.SingleFixIntentionTool;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

/**
 * An intention for a java element which is accepted by a predicate: the closest parent of the leaf at the caret.
 */
public abstract class Intention extends SingleFixIntentionTool {
    private final PsiElementPredicate myPredicate;

    protected Intention() {
        myPredicate = getElementPredicate();
    }

    @Override
    public Language getLanguage() {
        return JavaLanguage.INSTANCE;
    }

    @Override
    @RequiredReadAction
    protected final @Nullable LocalizeValue getFixName(IntentionContext context) {
        PsiElement element = findMatchingElement(context);
        return element == null ? null : getFixName(element);
    }

    /**
     * @param element the element accepted by the predicate
     * @return the name of the fix, null if it is not offered
     */
    @RequiredReadAction
    protected @Nullable LocalizeValue getFixName(PsiElement element) {
        return getName();
    }

    @Override
    @RequiredReadAction
    public final void applyFix(IntentionContext context) {
        PsiElement element = findMatchingElement(context);
        if (element != null) {
            processIntention(context.editor(), element);
        }
    }

    protected abstract void processIntention(PsiElement element);

    protected void processIntention(Editor editor, PsiElement element) {
        processIntention(element);
    }

    protected abstract PsiElementPredicate getElementPredicate();

    protected static void replaceExpression(String newExpression, PsiExpression expression) {
        Project project = expression.getProject();
        PsiElementFactory factory = JavaPsiFacade.getElementFactory(project);
        PsiExpression newCall = factory.createExpressionFromText(newExpression, expression);
        PsiElement insertedElement = expression.replace(newCall);
        CodeStyleManager codeStyleManager = CodeStyleManager.getInstance(project);
        codeStyleManager.reformat(insertedElement);
    }

    protected static void replaceExpressionWithNegatedExpression(PsiExpression newExpression, PsiExpression expression) {
        Project project = expression.getProject();
        PsiElementFactory factory = JavaPsiFacade.getElementFactory(project);
        PsiExpression expressionToReplace = expression;
        String newExpressionText = newExpression.getText();
        String expString;
        if (BoolUtils.isNegated(expression)) {
            expressionToReplace = BoolUtils.findNegation(expression);
            expString = newExpressionText;
        }
        else if (ComparisonUtils.isComparison(newExpression)) {
            PsiBinaryExpression binaryExpression = (PsiBinaryExpression) newExpression;
            String negatedComparison = ComparisonUtils.getNegatedComparison(binaryExpression.getOperationTokenType());
            PsiExpression lhs = binaryExpression.getLOperand();
            PsiExpression rhs = binaryExpression.getROperand();
            assert rhs != null;
            expString = lhs.getText() + negatedComparison + rhs.getText();
        }
        else {
            if (ParenthesesUtils.getPrecedence(newExpression) > ParenthesesUtils.PREFIX_PRECEDENCE) {
                expString = "!(" + newExpressionText + ')';
            }
            else {
                expString = '!' + newExpressionText;
            }
        }
        PsiExpression newCall = factory.createExpressionFromText(expString, expression);
        assert expressionToReplace != null;
        PsiElement insertedElement = expressionToReplace.replace(newCall);
        CodeStyleManager codeStyleManager = CodeStyleManager.getInstance(project);
        codeStyleManager.reformat(insertedElement);
    }

    protected static void replaceExpressionWithNegatedExpressionString(String newExpression, PsiExpression expression) {
        Project project = expression.getProject();
        JavaPsiFacade psiFacade = JavaPsiFacade.getInstance(project);
        PsiElementFactory factory = psiFacade.getElementFactory();
        PsiExpression expressionToReplace = expression;
        String expString;
        if (BoolUtils.isNegated(expression)) {
            expressionToReplace = BoolUtils.findNegation(expressionToReplace);
            expString = newExpression;
        }
        else {
            PsiElement parent = expressionToReplace.getParent();
            while (parent instanceof PsiParenthesizedExpression) {
                expressionToReplace = (PsiExpression) parent;
                parent = parent.getParent();
            }
            expString = "!(" + newExpression + ')';
        }
        PsiExpression newCall = factory.createExpressionFromText(expString, expression);
        assert expressionToReplace != null;
        PsiElement insertedElement = expressionToReplace.replace(newCall);
        CodeStyleManager codeStyleManager = CodeStyleManager.getInstance(project);
        codeStyleManager.reformat(insertedElement);
    }

    protected static void replaceStatement(String newStatementText, PsiStatement statement) {
        Project project = statement.getProject();
        PsiElementFactory factory = JavaPsiFacade.getElementFactory(project);
        PsiStatement newStatement = factory.createStatementFromText(newStatementText, statement);
        PsiElement insertedElement = statement.replace(newStatement);
        CodeStyleManager codeStyleManager = CodeStyleManager.getInstance(project);
        codeStyleManager.reformat(insertedElement);
    }

    protected static void replaceStatementAndShorten(String newStatementText, PsiStatement statement) {
        Project project = statement.getProject();
        JavaPsiFacade psiFacade = JavaPsiFacade.getInstance(project);
        PsiElementFactory factory = psiFacade.getElementFactory();
        PsiStatement newStatement = factory.createStatementFromText(newStatementText, statement);
        PsiElement insertedElement = statement.replace(newStatement);
        JavaCodeStyleManager javaCodeStyleManager = JavaCodeStyleManager.getInstance(project);
        PsiElement shortenedElement = javaCodeStyleManager.shortenClassReferences(insertedElement);
        CodeStyleManager codeStyleManager = CodeStyleManager.getInstance(project);
        codeStyleManager.reformat(shortenedElement);
    }

    protected static void addStatementBefore(String newStatementText, PsiReturnStatement anchor) {
        Project project = anchor.getProject();
        PsiElementFactory factory = JavaPsiFacade.getElementFactory(project);
        PsiStatement newStatement = factory.createStatementFromText(newStatementText, anchor);
        PsiElement addedStatement = anchor.getParent().addBefore(newStatement, anchor);
        CodeStyleManager.getInstance(project).reformat(addedStatement);
    }

    /**
     * Looks from the leaf after the caret, and if it gives nothing from the one before.
     */
    @RequiredReadAction
    private @Nullable PsiElement findMatchingElement(IntentionContext context) {
        PsiFile file = context.file();
        if (!IntentionContext.canModify(file)) {
            return null;
        }
        PsiElement element = findMatchingElement(file.findElementAt(context.offset()), context.editor());
        return element != null ? element : findMatchingElement(file.findElementAt(context.offset() - 1), context.editor());
    }

    private @Nullable PsiElement findMatchingElement(@Nullable PsiElement leaf, Editor editor) {
        for (PsiElement element = leaf; element != null && !(element instanceof PsiFile); element = element.getParent()) {
            if (!JavaLanguage.INSTANCE.equals(element.getLanguage())) {
                break;
            }
            boolean satisfied = myPredicate instanceof PsiElementEditorPredicate editorPredicate
                ? editorPredicate.satisfiedBy(element, editor)
                : myPredicate.satisfiedBy(element);
            if (satisfied) {
                return element;
            }
        }
        return null;
    }
}
