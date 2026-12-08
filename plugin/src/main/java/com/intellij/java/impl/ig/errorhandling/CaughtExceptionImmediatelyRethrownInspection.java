/*
 * Copyright 2007-2012 Bas Leijdekkers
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
package com.intellij.java.impl.ig.errorhandling;

import com.intellij.java.analysis.codeInspection.ParenthesesUtils;
import com.intellij.java.impl.ig.psiutils.VariableSearchUtils;
import com.intellij.java.language.psi.*;
import com.siyeh.ig.BaseInspection;
import com.siyeh.ig.BaseInspectionVisitor;
import com.siyeh.ig.InspectionGadgetsFix;
import com.siyeh.localize.InspectionGadgetsLocalize;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.util.query.Query;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiReference;
import consulo.language.psi.search.ReferencesSearch;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.util.lang.ref.SimpleReference;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

@ExtensionImpl
public class CaughtExceptionImmediatelyRethrownInspection extends BaseInspection {
    @Override
    public LocalizeValue getDisplayName() {
        return InspectionGadgetsLocalize.caughtExceptionImmediatelyRethrownDisplayName();
    }

    @Override
    protected String buildErrorString(Object... infos) {
        return InspectionGadgetsLocalize.caughtExceptionImmediatelyRethrownProblemDescriptor().get();
    }

    @Override
    public boolean isEnabledByDefault() {
        return true;
    }

    @Override
    @Nullable
    protected InspectionGadgetsFix buildFix(Object... infos) {
        PsiTryStatement tryStatement = (PsiTryStatement) infos[0];
        boolean removeTryCatch = tryStatement.getCatchSections().length == 1 && tryStatement.getFinallyBlock() == null &&
            tryStatement.getResourceList() == null;
        return new DeleteCatchSectionFix(removeTryCatch);
    }

    private static class DeleteCatchSectionFix extends InspectionGadgetsFix {
        private final boolean removeTryCatch;

        DeleteCatchSectionFix(boolean removeTryCatch) {
            this.removeTryCatch = removeTryCatch;
        }

        @Override
        public LocalizeValue getName() {
          return removeTryCatch
              ? InspectionGadgetsLocalize.removeTryCatchQuickfix()
              : InspectionGadgetsLocalize.deleteCatchSectionQuickfix();
        }

        @Override
        @RequiredWriteAction
        protected void doFix(Project project, ProblemDescriptor descriptor) throws IncorrectOperationException {
            if (!(descriptor.getPsiElement().getParent() instanceof PsiParameter parameter)) {
                return;
            }
            if (!(parameter.getParent() instanceof PsiCatchSection catchSection)) {
                return;
            }
            PsiTryStatement tryStatement = catchSection.getTryStatement();
            if (removeTryCatch) {
                PsiCodeBlock codeBlock = tryStatement.getTryBlock();
                if (codeBlock == null) {
                    return;
                }
                PsiStatement[] statements = codeBlock.getStatements();
                if (statements.length == 0) {
                    tryStatement.delete();
                    return;
                }
                PsiElement containingElement = tryStatement.getParent();
                boolean keepBlock = !(containingElement instanceof PsiCodeBlock parentBlock)
                    || VariableSearchUtils.containsConflictingDeclarations(codeBlock, parentBlock);
                if (keepBlock) {
                    JavaPsiFacade psiFacade = JavaPsiFacade.getInstance(project);
                    PsiElementFactory factory = psiFacade.getElementFactory();
                    PsiBlockStatement resultStatement = (PsiBlockStatement) factory.createStatementFromText("{}",
                        descriptor.getPsiElement()
                    );
                    PsiCodeBlock resultBlock = resultStatement.getCodeBlock();
                    for (PsiStatement statement : statements) {
                        resultBlock.add(statement);
                    }
                    tryStatement.replace(resultStatement);
                }
                else {
                    for (PsiStatement statement : statements) {
                        containingElement.addBefore(statement, tryStatement);
                    }
                    tryStatement.delete();
                }
            }
            else {
                catchSection.delete();
            }
        }
    }

    @Override
    public BaseInspectionVisitor buildVisitor() {
        return new CaughtExceptionImmediatelyRethrownVisitor();
    }

    private static class CaughtExceptionImmediatelyRethrownVisitor extends BaseInspectionVisitor {
        @Override
        @RequiredReadAction
        public void visitThrowStatement(PsiThrowStatement statement) {
            super.visitThrowStatement(statement);
            if (!(ParenthesesUtils.stripParentheses(statement.getException()) instanceof PsiReferenceExpression ref)) {
                return;
            }
            PsiStatement previousStatement = PsiTreeUtil.getPrevSiblingOfType(statement, PsiStatement.class);
            if (previousStatement != null) {
                return;
            }
            if (statement.getParent() instanceof PsiStatement) {
                // e.g. if (notsure) throw e;
                return;
            }
            if (!(ref.resolve() instanceof PsiParameter parameter)) {
                return;
            }
            if (!(parameter.getDeclarationScope() instanceof PsiCatchSection catchSection)) {
                return;
            }
            PsiCodeBlock block = PsiTreeUtil.getParentOfType(statement, PsiCodeBlock.class);
            if (block == null) {
                return;
            }
            PsiElement blockParent = block.getParent();
            if (blockParent != catchSection) {
                // e.g. if (notsure) { throw e; }
                return;
            }
            if (isSuperClassExceptionCaughtLater(parameter, catchSection)) {
                return;
            }
            Query<PsiReference> query = ReferencesSearch.search(parameter);
            for (PsiReference reference : query) {
                if (reference.getElement() != ref) {
                    return;
                }
            }
            PsiTryStatement tryStatement = catchSection.getTryStatement();
            registerVariableError(parameter, tryStatement);
        }

        private static boolean isSuperClassExceptionCaughtLater(PsiVariable parameter, PsiCatchSection catchSection) {
            PsiTryStatement tryStatement = catchSection.getTryStatement();
            PsiCatchSection[] catchSections = tryStatement.getCatchSections();
            int index = 0;
            while (catchSections[index] != catchSection && index < catchSections.length) {
                index++;
            }
            PsiType type = parameter.getType();
            Set<PsiClass> parameterClasses = new HashSet<>();
            processExceptionClasses(type, aClass -> {
                parameterClasses.add(aClass);
                return true;
            });
            if (parameterClasses.isEmpty()) {
                return false;
            }
            SimpleReference<Boolean> superClassExceptionType = new SimpleReference<>(Boolean.FALSE);
            for (int i = index; i < catchSections.length; i++) {
                PsiCatchSection nextCatchSection = catchSections[i];
                PsiParameter nextParameter = nextCatchSection.getParameter();
                if (nextParameter == null) {
                    continue;
                }
                PsiType nextType = nextParameter.getType();
                processExceptionClasses(nextType, aClass -> {
                    for (PsiClass parameterClass : parameterClasses) {
                        if (parameterClass.isInheritor(aClass, true)) {
                            superClassExceptionType.set(Boolean.TRUE);
                            return false;
                        }
                    }
                    return true;
                });
                if (superClassExceptionType.get()) {
                    return true;
                }
            }
            return false;
        }

        private static void processExceptionClasses(PsiType type, Predicate<PsiClass> processor) {
            if (type instanceof PsiClassType) {
                PsiClassType classType = (PsiClassType) type;
                PsiClass aClass = classType.resolve();
                if (aClass != null) {
                    processor.test(aClass);
                }
            }
            else if (type instanceof PsiDisjunctionType disjunctionType) {
                for (PsiType disjunction : disjunctionType.getDisjunctions()) {
                    if (!(disjunction instanceof PsiClassType classType)) {
                        continue;
                    }
                    PsiClass aClass = classType.resolve();
                    if (aClass != null) {
                        processor.test(aClass);
                    }
                }
            }
        }
    }
}