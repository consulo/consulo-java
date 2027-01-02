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
package com.intellij.java.impl.codeInsight.daemon.impl.quickfix;

import com.intellij.java.language.psi.*;
import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.codeEditor.util.AWTEditorUtil;
import consulo.document.util.TextRange;
import consulo.java.analysis.impl.localize.JavaQuickFixLocalize;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.completion.lookup.LookupElement;
import consulo.language.editor.completion.lookup.LookupElementBuilder;
import consulo.language.editor.inspection.FileModifier;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.template.*;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiNamedElement;
import consulo.language.psi.PsiUtilCore;
import consulo.language.psi.resolve.BaseScopeProcessor;
import consulo.language.psi.resolve.ResolveState;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;

import java.util.*;

/**
 * @author mike
 * @since 2002-08-20
 */
public class RenameWrongRefFix implements LocalQuickFix {
    private final PsiReferenceExpression myRefExpr;
    private static final String INPUT_VARIABLE_NAME = "INPUTVAR";
    private static final String OTHER_VARIABLE_NAME = "OTHERVAR";
    private final boolean myUnresolvedOnly;

    public RenameWrongRefFix(PsiReferenceExpression refExpr) {
        this(refExpr, false);
    }

    public RenameWrongRefFix(PsiReferenceExpression refExpr, boolean unresolvedOnly) {
        myRefExpr = refExpr;
        myUnresolvedOnly = unresolvedOnly;
    }

    @Override
    public LocalizeValue getName() {
        return JavaQuickFixLocalize.renameWrongReferenceText();
    }

    @Override
    @RequiredReadAction
    public boolean isAvailable(ProblemDescriptor descriptor) {
        Editor editor = descriptor.getEditor();
        if (!myRefExpr.isValid() || !myRefExpr.getManager().isInProject(myRefExpr)) {
            return false;
        }
        int offset = editor.getCaretModel().getOffset();
        PsiElement refName = myRefExpr.getReferenceNameElement();
        if (refName == null) {
            return false;
        }
        TextRange textRange = refName.getTextRange();
        if (textRange == null || offset < textRange.getStartOffset() ||
            offset > textRange.getEndOffset()) {
            return false;
        }

        return !CreateFromUsageUtils.isValidReference(myRefExpr, myUnresolvedOnly);
    }

    private class ReferenceNameExpression extends Expression {
        class HammingComparator implements Comparator<LookupElement> {
            @Override
            public int compare(LookupElement lookupItem1, LookupElement lookupItem2) {
                String s1 = lookupItem1.getLookupString();
                String s2 = lookupItem2.getLookupString();
                int diff1 = 0;
                for (int i = 0; i < Math.min(s1.length(), myOldReferenceName.length()); i++) {
                    if (s1.charAt(i) != myOldReferenceName.charAt(i)) {
                        diff1++;
                    }
                }
                int diff2 = 0;
                for (int i = 0; i < Math.min(s2.length(), myOldReferenceName.length()); i++) {
                    if (s2.charAt(i) != myOldReferenceName.charAt(i)) {
                        diff2++;
                    }
                }
                return diff1 - diff2;
            }
        }

        ReferenceNameExpression(LookupElement[] items, String oldReferenceName) {
            myItems = items;
            myOldReferenceName = oldReferenceName;
            Arrays.sort(myItems, new HammingComparator());
        }

        LookupElement[] myItems;
        private final String myOldReferenceName;

        @Override
        public Result calculateResult(ExpressionContext context) {
            if (myItems == null || myItems.length == 0) {
                return new TextResult(myOldReferenceName);
            }
            return new TextResult(myItems[0].getLookupString());
        }

        @Override
        public Result calculateQuickResult(ExpressionContext context) {
            return null;
        }

        @Override
        public LookupElement[] calculateLookupItems(ExpressionContext context) {
            if (myItems == null || myItems.length == 1) {
                return null;
            }
            return myItems;
        }
    }

    @RequiredReadAction
    private LookupElement[] collectItems() {
        Set<LookupElement> items = new LinkedHashSet<>();
        boolean qualified = myRefExpr.getQualifierExpression() != null;

        if (!qualified && !(myRefExpr.getParent() instanceof PsiMethodCallExpression)) {
            PsiVariable[] vars = CreateFromUsageUtils.guessMatchingVariables(myRefExpr);
            for (PsiVariable var : vars) {
                items.add(LookupElementBuilder.create(var.getName()));
            }
        }
        else {
            class MyScopeProcessor extends BaseScopeProcessor {
                List<PsiElement> myResult = new ArrayList<>();
                boolean myFilterMethods;
                boolean myFilterStatics = false;

                @RequiredReadAction
                MyScopeProcessor(PsiReferenceExpression refExpression) {
                    myFilterMethods = refExpression.getParent() instanceof PsiMethodCallExpression;
                    PsiExpression qualifier = refExpression.getQualifierExpression();
                    if (qualifier instanceof PsiReferenceExpression ref) {
                        PsiElement e = ref.resolve();
                        myFilterStatics = e instanceof PsiClass;
                    }
                    else if (qualifier == null) {
                        PsiModifierListOwner scope = PsiTreeUtil.getParentOfType(refExpression, PsiModifierListOwner.class);
                        myFilterStatics = scope != null && scope.hasModifierProperty(PsiModifier.STATIC);
                    }
                }

                @Override
                public boolean execute(PsiElement element, ResolveState state) {
                    if (element instanceof PsiNamedElement
                        && element instanceof PsiModifierListOwner modifierListOwner
                        && myFilterMethods == element instanceof PsiMethod) {
                        if (modifierListOwner.hasModifierProperty(PsiModifier.STATIC) == myFilterStatics) {
                            myResult.add(element);
                        }
                    }
                    return true;
                }

                public PsiElement[] getVariants() {
                    return PsiUtilCore.toPsiElementArray(myResult);
                }
            }

            items.add(LookupElementBuilder.create(myRefExpr.getReferenceName()));
            MyScopeProcessor processor = new MyScopeProcessor(myRefExpr);
            myRefExpr.processVariants(processor);
            PsiElement[] variants = processor.getVariants();
            for (PsiElement variant : variants) {
                items.add(LookupElementBuilder.create(((PsiNamedElement) variant).getName()));
            }
        }

        return items.toArray(new LookupElement[items.size()]);
    }

    @Override
    @RequiredUIAccess
    public void applyFix(Project project, ProblemDescriptor descriptor) {
        Editor editor = descriptor.getEditor();
        PsiFile file = descriptor.getFile();
        if (!FileModificationService.getInstance().prepareFileForWrite(file)) {
            return;
        }
        PsiReferenceExpression[] refs = CreateFromUsageUtils.collectExpressions(myRefExpr, PsiMember.class, PsiFile.class);
        PsiElement element = PsiTreeUtil.getParentOfType(myRefExpr, PsiMember.class, PsiFile.class);
        LookupElement[] items = collectItems();
        ReferenceNameExpression refExpr = new ReferenceNameExpression(items, myRefExpr.getReferenceName());

        TemplateBuilder builder = TemplateBuilderFactory.getInstance().createTemplateBuilder(element);
        for (PsiReferenceExpression expr : refs) {
            if (!expr.equals(myRefExpr)) {
                builder.replaceElement(expr.getReferenceNameElement(), OTHER_VARIABLE_NAME, INPUT_VARIABLE_NAME, false);
            }
            else {
                builder.replaceElement(expr.getReferenceNameElement(), INPUT_VARIABLE_NAME, refExpr, true);
            }
        }

        boolean isPhysical = file.isPhysical();
        float proportion = isPhysical ? AWTEditorUtil.calcVerticalScrollProportion(editor) : 0;
        editor.getCaretModel().moveToOffset(element.getTextRange().getStartOffset());

        /*for (int i = refs.length - 1; i >= 0; i--) {
            TextRange range = refs[i].getReferenceNameElement().getTextRange();
            document.deleteString(range.getStartOffset(), range.getEndOffset());
        }*/

        Template template = builder.buildInlineTemplate();
        editor.getCaretModel().moveToOffset(element.getTextRange().getStartOffset());

        TemplateManager.getInstance(project).startTemplate(editor, template);

        if (isPhysical) {
            AWTEditorUtil.setVerticalScrollProportion(editor, proportion);
        }
    }

    @Override
    @RequiredReadAction
    public FileModifier getFileModifierForPreview(PsiFile target) {
        return new RenameWrongRefFix(PsiTreeUtil.findSameElementInCopy(myRefExpr, target), myUnresolvedOnly);
    }

    @Override
    public boolean startInWriteAction() {
        return true;
    }
}
