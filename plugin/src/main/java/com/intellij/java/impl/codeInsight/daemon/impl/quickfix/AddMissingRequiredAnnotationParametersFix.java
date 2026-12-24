/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
import consulo.document.Document;
import consulo.java.analysis.impl.localize.JavaQuickFixLocalize;
import consulo.language.editor.inspection.FileModifier;
import consulo.language.editor.intention.SyntheticIntentionAction;
import consulo.language.editor.template.EmptyExpression;
import consulo.language.editor.template.TemplateBuilder;
import consulo.language.editor.template.TemplateBuilderFactory;
import consulo.language.editor.template.TemplateManager;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.primitive.objects.ObjectIntMap;
import consulo.util.collection.primitive.objects.ObjectMaps;
import consulo.util.lang.Pair;
import consulo.util.lang.StringUtil;

import java.util.Collection;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * @author Dmitry Batkovich
 */
public class AddMissingRequiredAnnotationParametersFix implements SyntheticIntentionAction {
    private static final Logger LOG = Logger.getInstance(AddMissingRequiredAnnotationParametersFix.class);

    private final PsiAnnotation myAnnotation;
    private final PsiMethod[] myAnnotationMethods;
    private final Collection<String> myMissedElements;

    public AddMissingRequiredAnnotationParametersFix(PsiAnnotation annotation,
                                                     PsiMethod[] annotationMethods,
                                                     Collection<String> missedElements) {
        if (missedElements.isEmpty()) {
            throw new IllegalArgumentException("missedElements can't be empty");
        }
        myAnnotation = annotation;
        myAnnotationMethods = annotationMethods;
        myMissedElements = missedElements;
    }

    @Override
    public LocalizeValue getText() {
        if (myMissedElements.size() == 1) {
            return JavaQuickFixLocalize.addMissingAnnotationSingleParameterFix(ContainerUtil.getFirstItem(myMissedElements));
        }
        else {
            return JavaQuickFixLocalize.addMissingAnnotationParametersFix(StringUtil.join(myMissedElements, ", "));
        }
    }

    @Override
    public boolean isAvailable(Project project, Editor editor, PsiFile file) {
        return myAnnotation.isValid();
    }

    @Override
    public void invoke(Project project,
                       Editor editor,
                       PsiFile file) throws IncorrectOperationException {
        PsiNameValuePair[] addedParameters = myAnnotation.getParameterList().getAttributes();

        ObjectIntMap<String> annotationsOrderMap = getAnnotationsOrderMap();
        SortedSet<Pair<String, PsiAnnotationMemberValue>> newParameters = new TreeSet<Pair<String,
            PsiAnnotationMemberValue>>((o1, o2) -> annotationsOrderMap.getInt(o1.getFirst()) - annotationsOrderMap.getInt(o2.getFirst()));
        boolean order = isAlreadyAddedOrdered(annotationsOrderMap, addedParameters);
        if (order) {
            if (addedParameters.length != 0) {
                PsiAnnotationParameterList parameterList = myAnnotation.getParameterList();
                parameterList.deleteChildRange(addedParameters[0], addedParameters[addedParameters.length - 1]);
                for (PsiNameValuePair addedParameter : addedParameters) {
                    String name = addedParameter.getName();
                    PsiAnnotationMemberValue value = addedParameter.getValue();
                    if (name == null || value == null) {
                        LOG.error(String.format("Invalid annotation parameter name = %s, value = %s", name, value));
                        continue;
                    }
                    newParameters.add(Pair.create(name, value));
                }
            }
        }

        PsiExpression nullValue = JavaPsiFacade.getElementFactory(project).createExpressionFromText(PsiKeyword
            .NULL, null);
        for (String misssedParameter : myMissedElements) {
            newParameters.add(Pair.<String, PsiAnnotationMemberValue>create(misssedParameter, nullValue));
        }

        TemplateBuilder builder = null;
        for (Pair<String, PsiAnnotationMemberValue> newParameter : newParameters) {
            PsiAnnotationMemberValue value = myAnnotation.setDeclaredAttributeValue(newParameter.getFirst(),
                newParameter.getSecond());
            if (myMissedElements.contains(newParameter.getFirst())) {
                if (builder == null) {
                    builder = TemplateBuilderFactory.getInstance().createTemplateBuilder(myAnnotation.getParameterList());
                }
                builder.replaceElement(value, new EmptyExpression(), true);
            }
        }

        if (!file.isPhysical()) {
            return;
        }

        editor.getCaretModel().moveToOffset(myAnnotation.getParameterList().getTextRange().getStartOffset());
        PsiDocumentManager documentManager = PsiDocumentManager.getInstance(project);
        Document document = documentManager.getDocument(file);
        if (document == null) {
            throw new IllegalStateException();
        }
        documentManager.doPostponedOperationsAndUnblockDocument(document);
        TemplateManager.getInstance(project).startTemplate(editor, builder.buildInlineTemplate(), null);
    }

    @Override
    @RequiredReadAction
    public FileModifier getFileModifierForPreview(PsiFile target) {
        return new AddMissingRequiredAnnotationParametersFix(
            PsiTreeUtil.findSameElementInCopy(myAnnotation, target),
            myAnnotationMethods,
            myMissedElements
        );
    }

    @Override
    public boolean startInWriteAction() {
        return true;
    }

    private ObjectIntMap<String> getAnnotationsOrderMap() {
        ObjectIntMap<String> map = ObjectMaps.newObjectIntHashMap();
        for (int i = 0; i < myAnnotationMethods.length; i++) {
            map.putInt(myAnnotationMethods[i].getName(), i);
        }
        return map;
    }

    private static boolean isAlreadyAddedOrdered(ObjectIntMap<String> orderMap, PsiNameValuePair[] addedParameters) {
        if (addedParameters.length <= 1) {
            return true;
        }
        int previousOrder = orderMap.getInt(addedParameters[0].getName());
        for (int i = 1; i < addedParameters.length; i++) {
            int currentOrder = orderMap.getInt(addedParameters[i].getName());
            if (currentOrder < previousOrder) {
                return false;
            }
            previousOrder = currentOrder;
        }
        return true;
    }
}
