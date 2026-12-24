/*
 * Copyright 2003-2007 Dave Griffith, Bas Leijdekkers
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
package com.intellij.java.impl.ig.initialization;

import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.PsiUtil;
import com.siyeh.ig.BaseInspection;
import com.siyeh.ig.BaseInspectionVisitor;
import com.siyeh.ig.InspectionGadgetsFix;
import com.siyeh.localize.InspectionGadgetsLocalize;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.language.ast.IElementType;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiReference;
import consulo.language.psi.search.ReferencesSearch;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;

import java.util.Collection;

@ExtensionImpl
public class NonThreadSafeLazyInitializationInspection extends BaseInspection {
    @Override
    public LocalizeValue getDisplayName() {
        return InspectionGadgetsLocalize.nonThreadSafeLazyInitializationDisplayName();
    }

    public String buildErrorString(Object... infos) {
        return InspectionGadgetsLocalize.nonThreadSafeLazyInitializationProblemDescriptor().get();
    }

    public BaseInspectionVisitor buildVisitor() {
        return new UnsafeSafeLazyInitializationVisitor();
    }

    private static class UnsafeSafeLazyInitializationVisitor extends BaseInspectionVisitor {
        @Override
        @RequiredReadAction
        public void visitAssignmentExpression(PsiAssignmentExpression expression) {
            super.visitAssignmentExpression(expression);
            if (expression.getLExpression() instanceof PsiReferenceExpression reference
                && reference.resolve() instanceof PsiField field
                && field.isStatic()
                && !isInStaticInitializer(expression)
                && !isInSynchronizedContext(expression)
                && isLazy(expression, reference)) {
                boolean assignedOnce = isAssignedOnce(field);
                boolean safeToDelete = isSafeToDeleteIfStatement(expression);
                registerError(reference, assignedOnce && safeToDelete);
            }
        }

        private static boolean isAssignedOnce(PsiElement referent) {
            int[] writeCount = new int[1];
            return ReferencesSearch.search(referent).forEach(reference -> {
                if (!(reference.getElement() instanceof PsiExpression expression) || !PsiUtil.isAccessedForWriting(expression)) {
                    return true;
                }
                return ++writeCount[0] != 2;
            });
        }

        private static boolean isSafeToDeleteIfStatement(PsiElement expression) {
            PsiIfStatement ifStatement = PsiTreeUtil.getParentOfType(expression, PsiIfStatement.class);
            if (ifStatement.getElseBranch() != null) {
                return false;
            }
            PsiStatement thenBranch = ifStatement.getThenBranch();
            if (thenBranch == null) {
                return false;
            }
            if (!(thenBranch instanceof PsiBlockStatement thenBlock)) {
                return true;
            }
            return thenBlock.getCodeBlock().getStatements().length == 1;
        }

        @RequiredReadAction
        private static boolean isLazy(PsiAssignmentExpression expression, PsiReferenceExpression lhs) {
            PsiIfStatement ifStatement = PsiTreeUtil.getParentOfType(expression, PsiIfStatement.class);
            if (ifStatement == null) {
                return false;
            }
            PsiExpression condition = ifStatement.getCondition();
            return condition != null && isNullComparison(condition, lhs);
        }

        @RequiredReadAction
        private static boolean isNullComparison(PsiExpression condition, PsiReferenceExpression reference) {
            if (!(condition instanceof PsiBinaryExpression)) {
                return false;
            }
            PsiBinaryExpression comparison = (PsiBinaryExpression) condition;
            IElementType tokenType = comparison.getOperationTokenType();
            if (!tokenType.equals(JavaTokenType.EQEQ)) {
                return false;
            }
            PsiExpression lhs = comparison.getLOperand();
            PsiExpression rhs = comparison.getROperand();
            if (rhs == null) {
                return false;
            }
            String lhsText = lhs.getText();
            String rhsText = rhs.getText();
            if (!PsiKeyword.NULL.equals(lhsText) &&
                !PsiKeyword.NULL.equals(rhsText)) {
                return false;
            }
            String referenceText = reference.getText();
            return referenceText.equals(lhsText) || referenceText.equals(rhsText);
        }

        private static boolean isInSynchronizedContext(PsiElement element) {
            PsiSynchronizedStatement syncBlock =
                PsiTreeUtil.getParentOfType(
                    element,
                    PsiSynchronizedStatement.class
                );
            if (syncBlock != null) {
                return true;
            }
            PsiMethod method =
                PsiTreeUtil.getParentOfType(
                    element,
                    PsiMethod.class
                );
            return method != null && method.hasModifierProperty(PsiModifier.SYNCHRONIZED) && method.isStatic();
        }

        private static boolean isInStaticInitializer(PsiElement element) {
            PsiClassInitializer initializer = PsiTreeUtil.getParentOfType(element, PsiClassInitializer.class);
            return initializer != null && initializer.isStatic();
        }
    }

    @Override
    protected InspectionGadgetsFix buildFix(Object... infos) {
        boolean isApplicable = (Boolean) infos[0];
        return isApplicable ? new IntroduceHolderFix() : null;
    }

    private static class IntroduceHolderFix extends InspectionGadgetsFix {
      @Override
      public LocalizeValue getName() {
        return LocalizeValue.localizeTODO("Introduce holder class");
      }

        @Override
        @RequiredReadAction
        public IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
            if (!(previewDescriptor.getPsiElement() instanceof PsiReferenceExpression expression
                    && expression.resolve() instanceof PsiField field
                    && field.hasModifierProperty(PsiModifier.PRIVATE)
                    && field.getContainingFile() == expression.getContainingFile())) {
                // the usages of a visible field are updated in other files too
                return IntentionPreviewInfo.EMPTY;
            }
            return super.generatePreview(project, previewDescriptor);
        }

        @Override
        @RequiredWriteAction
        protected void doFix(Project project, ProblemDescriptor descriptor) throws IncorrectOperationException {
            PsiReferenceExpression expression = (PsiReferenceExpression) descriptor.getPsiElement();
            if (!(expression.resolve() instanceof PsiField field)) {
                return;
            }
            String holderName = suggestHolderName(field);
            String text = "private static class " + holderName
                + " {" +
                "private static final " + field.getType().getCanonicalText() + " " +
                field.getName() + " = " + ((PsiAssignmentExpression) expression.getParent()).getRExpression().getText() + ";"
                + "}";
            PsiElementFactory elementFactory = JavaPsiFacade.getInstance(field.getProject()).getElementFactory();
            PsiClass holder = elementFactory.createClassFromText(text, field).getInnerClasses()[0];
            PsiMethod method = PsiTreeUtil.getParentOfType(expression, PsiMethod.class);
            method.getParent().addBefore(holder, method);

            PsiIfStatement ifStatement = PsiTreeUtil.getParentOfType(expression, PsiIfStatement.class);
            ifStatement.delete();

            PsiExpression holderReference = elementFactory.createExpressionFromText(holderName + "." + field.getName(), field);
            Collection<PsiReference> references = ReferencesSearch.search(field).findAll();
            for (PsiReference reference : references) {
                PsiElement element = reference.getElement();
                element.replace(holderReference);
            }
            field.delete();
        }

        private static String suggestHolderName(PsiField field) {
            String string = field.getType().getDeepComponentType().getPresentableText();
            int index = string.indexOf('<');
            if (index != -1) {
                string = string.substring(0, index);
            }
            return string + "Holder";
        }
    }
}