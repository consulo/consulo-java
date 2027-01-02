/*
 * Copyright 2000-2011 JetBrains s.r.o.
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

import com.intellij.java.analysis.impl.codeInsight.daemon.impl.analysis.JavaHighlightUtil;
import com.intellij.java.impl.codeInsight.generation.PsiFieldMember;
import com.intellij.java.impl.codeInsight.generation.PsiMethodMember;
import com.intellij.java.impl.codeInsight.intention.impl.AssignFieldFromParameterAction;
import com.intellij.java.impl.codeInsight.intention.impl.FieldFromParameterUtils;
import com.intellij.java.impl.refactoring.changeSignature.ParameterInfoImpl;
import com.intellij.java.impl.refactoring.util.RefactoringUtil;
import com.intellij.java.language.codeInsight.NullableNotNullManager;
import com.intellij.java.language.impl.codeInsight.generation.PsiElementClassMember;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.java.language.psi.codeStyle.VariableKind;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.codeEditor.Editor;
import consulo.ide.impl.idea.ide.util.MemberChooser;
import consulo.java.analysis.impl.localize.JavaQuickFixLocalize;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.refactoring.rename.SuggestedNameInfo;
import consulo.language.psi.*;
import consulo.language.psi.scope.LocalSearchScope;
import consulo.language.psi.search.ReferencesSearch;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awt.DialogWrapper;
import consulo.util.collection.Maps;
import consulo.util.dataholder.Key;
import consulo.util.lang.Comparing;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.concurrent.CompletableFuture;

public class CreateConstructorParameterFromFieldFix implements LocalQuickFix {
    private static final Key<Map<SmartPsiElementPointer<PsiField>, Boolean>> FIELDS = Key.create("CONSTRUCTOR_PARAMS");

    private final SmartPsiElementPointer<PsiField> myField;
    private final PsiClass myClass;

    public CreateConstructorParameterFromFieldFix(PsiField field) {
        myClass = field.getContainingClass();
        myField = SmartPointerManager.getInstance(field.getProject()).createSmartPsiElementPointer(field);
        if (myClass != null) {
            getFieldsToFix().add(myField);
        }
    }

    @Override
    public LocalizeValue getName() {
        if (getFieldsToFix().size() > 1 && myClass.getConstructors().length <= 1) {
            return LocalizeValue.localizeTODO("Add constructor parameters");
        }
        return JavaQuickFixLocalize.addConstructorParameterName();
    }

    @Override
    @RequiredReadAction
    public boolean isAvailable(ProblemDescriptor descriptor) {
        return isAvailable(getField());
    }

    @RequiredReadAction
    private static boolean isAvailable(PsiField field) {
        PsiClass containingClass = field == null ? null : field.getContainingClass();
        return field != null
            && field.getManager().isInProject(field)
            && !field.isStatic()
            && containingClass != null
            && !(containingClass instanceof PsiSyntheticClass)
            && containingClass.getName() != null;
    }

    @Override
    @RequiredUIAccess
    public void applyFix(Project project, ProblemDescriptor descriptor) {
        Editor editor = descriptor.getEditor();
        PsiFile file = descriptor.getFile();
        if (!FileModificationService.getInstance().prepareFileForWrite(file)) {
            return;
        }

        PsiMethod[] constructors = myClass.getConstructors();
        if (constructors.length == 0) {
            AddDefaultConstructorFix defaultConstructorFix = new AddDefaultConstructorFix(myClass);
            Application.get().runWriteAction(() -> defaultConstructorFix.applyFix());
            constructors = myClass.getConstructors();
        }
        Arrays.sort(constructors, new Comparator<>() {
            @Override
            public int compare(PsiMethod c1, PsiMethod c2) {
                PsiMethod cc1 = RefactoringUtil.getChainedConstructor(c1);
                PsiMethod cc2 = RefactoringUtil.getChainedConstructor(c2);
                if (cc1 == c2) {
                    return 1;
                }
                if (cc2 == c1) {
                    return -1;
                }
                if (cc1 == null) {
                    return cc2 == null ? 0 : compare(c1, cc2);
                }
                else {
                    return cc2 == null ? compare(cc1, c2) : compare(cc1, cc2);
                }
            }
        });
        List<PsiMethod> constrs = filterConstructorsIfFieldAlreadyAssigned(constructors, getField());
        if (constrs.size() > 1) {
            PsiMethodMember[] members = new PsiMethodMember[constrs.size()];
            int i = 0;
            for (PsiMethod constructor : constrs) {
                members[i++] = new PsiMethodMember(constructor);
            }
            List<PsiMethodMember> elements;
            if (Application.get().isUnitTestMode()) {
                elements = Arrays.asList(members);
            }
            else {
                MemberChooser<PsiMethodMember> chooser = new MemberChooser<>(members, false, true, project);
                chooser.setTitle("Choose constructors to add parameter to");
                chooser.show();
                elements = chooser.getSelectedElements();
                if (elements == null) {
                    return;
                }
            }

            addParameterToConstructors(project, file, editor, elements, 0, getField());

        }
        else if (!constrs.isEmpty()) {
            Collection<SmartPsiElementPointer<PsiField>> fieldsToFix = getFieldsToFix();
            try {
                PsiMethod constructor = constrs.get(0);
                Set<PsiField> fields = new LinkedHashSet<>();
                getFieldsToFix().add(myField);
                for (SmartPsiElementPointer<PsiField> elementPointer : fieldsToFix) {
                    PsiField field = elementPointer.getElement();
                    if (field != null && isAvailable(field) && filterConstructorsIfFieldAlreadyAssigned(
                        new PsiMethod[]{constructor},
                        field
                    ).contains(constructor)) {
                        fields.add(field);
                    }
                }
                if (constrs.size() == constructors.length && fields.size() > 1 && !Application.get().isUnitTestMode()) {
                    PsiFieldMember[] members = new PsiFieldMember[fields.size()];
                    int i = 0;
                    for (PsiField field : fields) {
                        members[i++] = new PsiFieldMember(field);
                    }
                    MemberChooser<PsiElementClassMember> chooser = new MemberChooser<>(members, false, true, project);
                    chooser.setTitle("Choose Fields to Generate Constructor Parameters for");
                    chooser.show();
                    if (chooser.getExitCode() != DialogWrapper.OK_EXIT_CODE) {
                        return;
                    }
                    List<PsiElementClassMember> selectedElements = chooser.getSelectedElements();
                    if (selectedElements == null) {
                        return;
                    }
                    fields.clear();
                    for (PsiElementClassMember member : selectedElements) {
                        fields.add((PsiField) member.getElement());
                    }
                }

                addParameterToConstructor(project, file, editor, constructor, constrs.size() == constructors.length
                    ? fields.toArray(new PsiField[fields.size()])
                    : new PsiField[]{getField()});
            }
            finally {
                fieldsToFix.clear();
            }
        }
    }

    private Collection<SmartPsiElementPointer<PsiField>> getFieldsToFix() {
        Map<SmartPsiElementPointer<PsiField>, Boolean> fields = myClass.getUserData(FIELDS);
        if (fields == null) {
            myClass.putUserData(FIELDS, fields = Maps.newConcurrentWeakHashMap());
        }
        final Map<SmartPsiElementPointer<PsiField>, Boolean> finalFields = fields;
        return new AbstractCollection<>() {
            @Override
            @RequiredReadAction
            public boolean add(SmartPsiElementPointer<PsiField> psiVariable) {
                PsiField field = psiVariable.getElement();
                if (field == null || !isAvailable(field)) {
                    return false;
                }
                return finalFields.put(psiVariable, Boolean.TRUE) == null;
            }

            @Override
            public Iterator<SmartPsiElementPointer<PsiField>> iterator() {
                return finalFields.keySet().iterator();
            }

            @Override
            public int size() {
                return finalFields.size();
            }

            @Override
            public void clear() {
                finalFields.clear();
            }
        };
    }

    @RequiredReadAction
    private static List<PsiMethod> filterConstructorsIfFieldAlreadyAssigned(PsiMethod[] constructors, PsiField field) {
        List<PsiMethod> result = new ArrayList<>(Arrays.asList(constructors));
        for (PsiReference reference : ReferencesSearch.search(field, new LocalSearchScope(constructors))) {
            PsiElement element = reference.getElement();
            if (element instanceof PsiReferenceExpression && PsiUtil.isOnAssignmentLeftHand((PsiExpression) element)) {
                result.remove(PsiTreeUtil.getParentOfType(element, PsiMethod.class));
            }
        }
        return result;
    }

    @RequiredUIAccess
    private static void addParameterToConstructors(
        Project project,
        PsiFile file,
        Editor editor,
        List<PsiMethodMember> members,
        int index,
        PsiField field
    ) {
        if (index >= members.size()) {
            return;
        }
        UIAccess uiAccess = UIAccess.current();
        addParameterToConstructor(project, file, editor, members.get(index).getElement(), new PsiField[]{field})
            .thenAccept(added -> {
                if (added) {
                    uiAccess.give(() -> addParameterToConstructors(project, file, editor, members, index + 1, field));
                }
            });
    }

    @RequiredUIAccess
    private static CompletableFuture<Boolean> addParameterToConstructor(
        Project project,
        PsiFile file,
        Editor editor,
        PsiMethod constructor,
        PsiField[] fields
    ) throws IncorrectOperationException {
        PsiParameterList parameterList = constructor.getParameterList();
        PsiParameter[] parameters = parameterList.getParameters();
        ParameterInfoImpl[] newParamInfos = new ParameterInfoImpl[parameters.length + fields.length];
        List<PsiVariable> params = new ArrayList<>(Arrays.asList(parameters));
        Collections.addAll(params, fields);
        Collections.sort(params, new FieldParameterComparator(parameterList));

        int i = 0;
        Map<PsiField, String> usedFields = new HashMap<>();
        for (PsiVariable param : params) {
            PsiType paramType = param.getType();
            if (param instanceof PsiParameter parameter) {
                newParamInfos[i++] = new ParameterInfoImpl(
                    parameterList.getParameterIndex(parameter),
                    param.getName(),
                    paramType,
                    param.getName()
                );
            }
            else {
                String uniqueParameterName = getUniqueParameterName(parameters, param, usedFields);
                usedFields.put((PsiField) param, uniqueParameterName);
                newParamInfos[i++] = new ParameterInfoImpl(-1, uniqueParameterName, paramType, uniqueParameterName);
            }
        }
        SmartPointerManager manager = SmartPointerManager.getInstance(project);
        SmartPsiElementPointer constructorPointer = manager.createSmartPsiElementPointer(constructor);

        PsiMethod fromText = JavaPsiFacade.getElementFactory(project).createMethodFromText(
            createDummyMethod(constructor, newParamInfos),
            constructor
        );
        PsiClass containingClass = constructor.getContainingClass();
        if (containingClass == null) {
            return CompletableFuture.completedFuture(false);
        }
        int minUsagesNumber = containingClass.findMethodsBySignature(fromText, false).length > 0 ? 0 : 1;
        return ChangeMethodSignatureFromUsageFix.performChange(
            project,
            editor,
            file,
            constructor,
            minUsagesNumber,
            newParamInfos,
            true,
            true,
            p -> {
                ParameterInfoImpl[] resultParams = p.toArray(new ParameterInfoImpl[0]);

                doCreate(project, editor, parameters, constructorPointer, resultParams, usedFields);
            }
        ).thenApply(parameterInfos -> parameterInfos != null);
    }

    private static String createDummyMethod(PsiMethod constructor, ParameterInfoImpl[] newParamInfos) {
        return constructor.getName() + "(" + StringUtil.join(
            newParamInfos,
            info -> info.getTypeText() + " " + info.getName(),
            ", "
        ) + "){}";
    }

    @RequiredReadAction
    private static String getUniqueParameterName(PsiParameter[] parameters, PsiVariable variable, Map<PsiField, String> usedNames) {
        JavaCodeStyleManager styleManager = JavaCodeStyleManager.getInstance(variable.getProject());
        SuggestedNameInfo nameInfo = styleManager
            .suggestVariableName(VariableKind.PARAMETER,
                styleManager.variableNameToPropertyName(variable.getName(), VariableKind.FIELD),
                null, variable.getType()
            );
        String newName = nameInfo.names[0];
        int n = 1;
        while (true) {
            if (isUnique(parameters, newName, usedNames)) {
                break;
            }
            newName = nameInfo.names[0] + n++;
        }
        return newName;
    }

    private static boolean isUnique(PsiParameter[] params, String newName, Map<PsiField, String> usedNames) {
        if (usedNames.containsValue(newName)) {
            return false;
        }
        for (PsiParameter parameter : params) {
            if (Comparing.strEqual(parameter.getName(), newName)) {
                return false;
            }
        }
        return true;
    }

    @RequiredReadAction
    private static boolean doCreate(
        Project project,
        Editor editor,
        PsiParameter[] parameters,
        SmartPsiElementPointer constructorPointer,
        ParameterInfoImpl[] parameterInfos,
        Map<PsiField, String> fields
    ) {
        PsiMethod constructor = (PsiMethod) constructorPointer.getElement();
        assert constructor != null;
        PsiParameter[] newParameters = constructor.getParameterList().getParameters();
        if (newParameters == parameters) {
            return false; //user must have canceled dialog
        }
        boolean created = false;
        // do not introduce assignment in chanined constructor
        if (JavaHighlightUtil.getChainedConstructors(constructor).isEmpty()) {
            for (PsiField field : fields.keySet()) {
                String defaultParamName = fields.get(field);
                PsiParameter parameter = findParamByName(defaultParamName, field.getType(), newParameters, parameterInfos);
                if (parameter == null) {
                    continue;
                }
                NullableNotNullManager.getInstance(field.getProject()).copyNullableOrNotNullAnnotation(field, parameter);
                AssignFieldFromParameterAction.addFieldAssignmentStatement(project, field, parameter, editor);
                created = true;
            }
        }
        return created;
    }

    @Nullable
    private static PsiParameter findParamByName(
        String newName,
        PsiType type,
        PsiParameter[] newParameters,
        ParameterInfoImpl[] parameterInfos
    ) {
        for (PsiParameter newParameter : newParameters) {
            if (Comparing.strEqual(newName, newParameter.getName())) {
                return newParameter;
            }
        }
        for (int i = 0; i < newParameters.length; i++) {
            if (parameterInfos[i].getOldIndex() == -1) {
                PsiParameter parameter = newParameters[i];
                PsiType paramType = parameterInfos[i].getTypeWrapper().getType(parameter, parameter.getManager());
                if (type.isAssignableFrom(paramType)) {
                    return parameter;
                }
            }
        }
        return null;
    }

    @RequiredReadAction
    private PsiField getField() {
        return myField.getElement();
    }

    @Override
    @RequiredReadAction
    public IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
        Editor editor = previewDescriptor.getEditor();
        PsiFile psiFile = previewDescriptor.getFile();
        PsiField originalField = getField();
        if (originalField == null || originalField.getContainingFile() != psiFile.getOriginalFile()) {
            return IntentionPreviewInfo.EMPTY;
        }
        PsiField field = PsiTreeUtil.findSameElementInCopy(originalField, psiFile);
        PsiClass containingClass = field.getContainingClass();
        if (containingClass == null) {
            return IntentionPreviewInfo.EMPTY;
        }
        if (containingClass.getConstructors().length == 0) {
            new AddDefaultConstructorFix(containingClass).applyFix();
        }
        List<PsiMethod> constructors = filterConstructorsIfFieldAlreadyAssigned(containingClass.getConstructors(), field);
        if (constructors.isEmpty()) {
            return IntentionPreviewInfo.EMPTY;
        }
        PsiMethod constructor = constructors.get(0);
        PsiParameterList parameterList = constructor.getParameterList();
        PsiParameter[] parameters = parameterList.getParameters();
        String parameterName = getUniqueParameterName(parameters, field, Map.of());
        PsiParameter newParameter = JavaPsiFacade.getElementFactory(project).createParameter(parameterName, field.getType());
        PsiParameter lastParameter = parameters.length == 0 ? null : parameters[parameters.length - 1];
        PsiElement addedParameter = lastParameter != null && lastParameter.isVarArgs()
            ? parameterList.addBefore(newParameter, lastParameter)
            : parameterList.add(newParameter);
        if (RefactoringUtil.getChainedConstructor(constructor) == null) {
            AssignFieldFromParameterAction.addFieldAssignmentStatement(project, field, (PsiParameter) addedParameter, editor);
        }
        return IntentionPreviewInfo.DIFF;
    }

    @Override
    public boolean startInWriteAction() {
        return false;
    }

    private static class FieldParameterComparator implements Comparator<PsiVariable> {
        private final PsiParameterList myParameterList;

        public FieldParameterComparator(PsiParameterList parameterList) {
            myParameterList = parameterList;
        }

        @Override
        public int compare(PsiVariable o1, PsiVariable o2) {

            if (o1 instanceof PsiParameter && ((PsiParameter) o1).isVarArgs()) {
                return 1;
            }
            if (o2 instanceof PsiParameter && ((PsiParameter) o2).isVarArgs()) {
                return -1;
            }

            if (o1 instanceof PsiField && o2 instanceof PsiField) {
                return o1.getTextOffset() - o2.getTextOffset();
            }
            if (o1 instanceof PsiParameter && o2 instanceof PsiParameter) {
                return myParameterList.getParameterIndex((PsiParameter) o1) - myParameterList.getParameterIndex((PsiParameter) o2);
            }

            if (o1 instanceof PsiField && o2 instanceof PsiParameter) {
                PsiField field = FieldFromParameterUtils.getParameterAssignedToField((PsiParameter) o2);
                if (field == null) {
                    return 1;
                }
                return o1.getTextOffset() - field.getTextOffset();
            }
            if (o1 instanceof PsiParameter && o2 instanceof PsiField) {
                PsiField field = FieldFromParameterUtils.getParameterAssignedToField((PsiParameter) o1);
                if (field == null) {
                    return -1;
                }
                return field.getTextOffset() - o2.getTextOffset();
            }

            return 0;
        }
    }
}
