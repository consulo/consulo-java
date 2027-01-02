/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package com.intellij.java.impl.codeInsight.intention.impl;

import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorColors;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.Language;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.highlight.HighlightManager;
import consulo.language.editor.intention.ElementIntentionTool;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.intention.preview.IntentionPreviewUtils;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.util.collection.primitive.ints.IntList;
import consulo.util.collection.primitive.ints.IntLists;
import consulo.util.lang.Comparing;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.PrimitiveIterator;

/**
 * @author ven
 */
@ExtensionImpl
public class AddOnDemandStaticImportAction extends ElementIntentionTool {
    private static final Logger LOG = Logger.getInstance(AddOnDemandStaticImportAction.class);

    @Override
    public String getId() {
        return "java.AddOnDemandStaticImportAction";
    }

    @Override
    public Language getLanguage() {
        return JavaLanguage.INSTANCE;
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupImports()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.addOnDemandStaticImportDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.addOnDemandStaticImportBefore(),
            JavaIntentionLocalize.addOnDemandStaticImportAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return CodeInsightLocalize.intentionAddOnDemandStaticImportFamily();
    }

    /**
     * Allows to check if static import may be performed for the given element.
     *
     * @param element element to check
     * @return target class that may be statically imported if any; <code>null</code> otherwise
     */
    @RequiredReadAction
    @Nullable
    public static PsiClass getClassToPerformStaticImport(PsiElement element) {
        if (!PsiUtil.isLanguageLevel5OrHigher(element)) {
            return null;
        }
        if (!(element instanceof PsiIdentifier) || !(element.getParent() instanceof PsiJavaCodeReferenceElement)) {
            return null;
        }
        PsiJavaCodeReferenceElement refExpr = (PsiJavaCodeReferenceElement) element.getParent();
        if (refExpr instanceof PsiMethodReferenceExpression) {
            return null;
        }
        PsiElement gParent = refExpr.getParent();
        if (gParent instanceof PsiMethodReferenceExpression
            || !(gParent instanceof PsiJavaCodeReferenceElement codeReference && !isParameterizedReference(codeReference))) {
            return null;
        }

        PsiElement resolved = refExpr.resolve();
        if (!(resolved instanceof PsiClass)) {
            return null;
        }
        PsiClass psiClass = (PsiClass) resolved;
        if (Comparing.strEqual(psiClass.getName(), psiClass.getQualifiedName()) || psiClass.hasModifierProperty(PsiModifier.PRIVATE)) {
            return null;
        }
        PsiFile file = refExpr.getContainingFile();
        if (!(file instanceof PsiJavaFile)) {
            return null;
        }
        PsiImportList importList = ((PsiJavaFile) file).getImportList();
        if (importList == null) {
            return null;
        }
        for (PsiImportStaticStatement statement : importList.getImportStaticStatements()) {
            PsiClass staticResolve = statement.resolveTargetClass();
            if (psiClass == staticResolve) {
                return null; //already imported
            }
        }

        return psiClass;
    }

    @Override
    @RequiredReadAction
    protected @Nullable LocalizeValue getFixName(IntentionContext context, PsiElement element) {
        PsiClass classToImport = getClassToPerformStaticImport(element);
        return classToImport == null ? null : CodeInsightLocalize.intentionAddOnDemandStaticImportText(classToImport.getQualifiedName());
    }

    @RequiredReadAction
    public static void invoke(Project project, PsiFile file, Editor editor, PsiElement element) {
        if (!FileModificationService.getInstance().prepareFileForWrite(file)) {
            return;
        }

        PsiJavaCodeReferenceElement refExpr = (PsiJavaCodeReferenceElement) element.getParent();
        final PsiClass aClass = (PsiClass) refExpr.resolve();
        if (aClass == null) {
            return;
        }
        PsiImportStaticStatement importStaticStatement =
            JavaPsiFacade.getInstance(file.getProject()).getElementFactory().createImportStaticStatement(aClass, "*");
        PsiImportList importList = ((PsiJavaFile) file).getImportList();
        if (importList == null) {
            return;
        }
        importList.add(importStaticStatement);

        List<PsiFile> roots = file.getViewProvider().getAllFiles();
        for (PsiFile root : roots) {
            PsiElement copy = root.copy();
            final PsiManager manager = root.getManager();

            final IntList expressionToDequalifyOffsets = IntLists.newArrayList();
            copy.accept(new JavaRecursiveElementWalkingVisitor() {
                int delta = 0;

                @Override
                @RequiredReadAction
                public void visitReferenceElement(PsiJavaCodeReferenceElement expression) {
                    if (isParameterizedReference(expression)) {
                        return;
                    }
                    PsiElement qualifierExpression = expression.getQualifier();
                    if (qualifierExpression instanceof PsiJavaCodeReferenceElement codeReference && codeReference.isReferenceTo(aClass)) {
                        try {
                            PsiElement resolved = expression.resolve();
                            int end = expression.getTextRange().getEndOffset();
                            qualifierExpression.delete();
                            delta += end - expression.getTextRange().getEndOffset();
                            PsiElement after = expression.resolve();
                            if (manager.areElementsEquivalent(after, resolved)) {
                                expressionToDequalifyOffsets.add(expression.getTextRange().getStartOffset() + delta);
                            }
                        }
                        catch (IncorrectOperationException e) {
                            LOG.error(e);
                        }
                    }
                    super.visitElement(expression);
                }
            });

            IntLists.reverse(expressionToDequalifyOffsets);
            for (PrimitiveIterator.OfInt iterator = expressionToDequalifyOffsets.iterator(); iterator.hasNext(); ) {
                int offset = iterator.nextInt();
                PsiJavaCodeReferenceElement expression =
                    PsiTreeUtil.findElementOfClassAtOffset(root, offset, PsiJavaCodeReferenceElement.class, false);
                if (expression == null) {
                    break;
                }

                PsiElement qualifierExpression = expression.getQualifier();
                if (qualifierExpression instanceof PsiJavaCodeReferenceElement codeReference && codeReference.isReferenceTo(aClass)) {
                    qualifierExpression.delete();
                    if (!IntentionPreviewUtils.isIntentionPreviewActive()) {
                        HighlightManager.getInstance(project).addRangeHighlight(
                            editor,
                            expression.getTextRange().getStartOffset(),
                            expression.getTextRange().getEndOffset(),
                            EditorColors.SEARCH_RESULT_ATTRIBUTES,
                            false,
                            null
                        );
                    }
                }
            }
        }
    }

    @Override
    @RequiredReadAction
    protected void applyFix(IntentionContext context, PsiElement element) {
        Project project = context.project();
        Editor editor = context.editor();
        invoke(project, element.getContainingFile(), editor, element);
    }

    @RequiredReadAction
    private static boolean isParameterizedReference(PsiJavaCodeReferenceElement expression) {
        if (expression.getParameterList() == null) {
            return false;
        }
        PsiReferenceParameterList parameterList = expression.getParameterList();
        return parameterList != null && parameterList.getFirstChild() != null;
    }
}
