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
package com.intellij.java.impl.refactoring.changeClassSignature;

import com.intellij.java.impl.refactoring.HelpID;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import consulo.annotation.access.RequiredReadAction;
import consulo.disposer.Disposable;
import consulo.document.Document;
import consulo.language.editor.refactoring.changeSignature.FormParameterRowEditor;
import consulo.language.editor.refactoring.changeSignature.ParameterRowEditor;
import consulo.language.editor.refactoring.changeSignature.RowEditorTable;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.RefactoringDialogDescriptor;
import consulo.language.findUsage.DescriptiveNameUtil;
import consulo.language.psi.PsiDocumentManager;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.LabeledLayoutStyle;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Changes the type parameters of a class. A parameter the class has already can only be moved or removed; a new one has
 * a name and the type the usages of the class get for it.
 */
public class ChangeClassSignatureDialog extends RefactoringDialogDescriptor {
    static final LocalizeValue REFACTORING_NAME = RefactoringLocalize.changeclasssignatureRefactoringName();

    /**
     * @param defaultValue the type for the usages, null for a parameter the class has already
     */
    private record Item(TypeParameterInfo info, @Nullable PsiTypeCodeFragment defaultValue) {
    }

    private final PsiClass myClass;
    private final PsiTypeParameter[] myOriginalParameters;
    private final RowEditorTable<Item> myParametersTable;

    @RequiredUIAccess
    public ChangeClassSignatureDialog(PsiClass aClass) {
        this(aClass, existingParameters(aClass));
    }

    /**
     * @param parameters the parameters to start with, each new one with the type for the usages
     */
    @RequiredUIAccess
    public ChangeClassSignatureDialog(PsiClass aClass, Map<TypeParameterInfo, @Nullable PsiTypeCodeFragment> parameters) {
        super(aClass.getProject(), REFACTORING_NAME);
        myClass = aClass;
        myOriginalParameters = aClass.getTypeParameters();

        List<Item> items = new ArrayList<>(parameters.size());
        parameters.forEach((info, defaultValue) -> items.add(new Item(info, defaultValue)));
        myParametersTable = new TypeParametersTable();
        myParametersTable.setItems(items);
    }

    private static Map<TypeParameterInfo, @Nullable PsiTypeCodeFragment> existingParameters(PsiClass aClass) {
        Map<TypeParameterInfo, @Nullable PsiTypeCodeFragment> result = new LinkedHashMap<>();
        for (int i = 0; i < aClass.getTypeParameters().length; i++) {
            result.put(new TypeParameterInfo(i), null);
        }
        return result;
    }

    @Override
    public @Nullable String getHelpId() {
        return HelpID.CHANGE_CLASS_SIGNATURE;
    }

    @Override
    @RequiredUIAccess
    protected Component createContentComponent(Disposable uiDisposable) {
        LabeledLayout parameters = LabeledLayout.create(
            RefactoringLocalize.changeclasssignatureParametersPanelBorderTitle(),
            myParametersTable.createComponent(),
            LabeledLayoutStyle.NO_INDENT
        );
        parameters.addStyle(LabeledLayoutStyle.NO_INDENT);

        DockLayout root = DockLayout.create();
        root.top(Label.create(RefactoringLocalize.changeclasssignatureClassLabelText(DescriptiveNameUtil.getDescriptiveName(myClass))));
        root.center(parameters);
        return root;
    }

    @Override
    @RequiredUIAccess
    protected void doAction() {
        myParametersTable.closeRowEditor();

        LocalizeValue message = validateAndCommitData();
        if (message != null) {
            setErrorText(message);
            return;
        }

        List<TypeParameterInfo> infos = new ArrayList<>();
        for (Item item : myParametersTable.getItems()) {
            infos.add(item.info());
        }
        invokeRefactoring(new ChangeClassSignatureProcessor(myProject, myClass, infos.toArray(new TypeParameterInfo[0])));
    }

    @RequiredReadAction
    private @Nullable LocalizeValue validateAndCommitData() {
        PsiNameHelper nameHelper = PsiNameHelper.getInstance(myProject);
        Set<String> names = new HashSet<>();
        for (Item item : myParametersTable.getItems()) {
            TypeParameterInfo info = item.info();
            String name = getName(info);
            if (!info.isForExistingParameter() && !nameHelper.isIdentifier(name)) {
                return RefactoringLocalize.errorWrongNameInput(name);
            }
            if (!names.add(name)) {
                return LocalizeValue.localizeTODO(myClass.getName() + " already contains type parameter " + name);
            }
        }

        for (Item item : myParametersTable.getItems()) {
            TypeParameterInfo info = item.info();
            PsiTypeCodeFragment defaultValue = item.defaultValue();
            if (defaultValue == null) {
                continue;
            }
            try {
                PsiType type = defaultValue.getType();
                if (type instanceof PsiPrimitiveType) {
                    return LocalizeValue.localizeTODO("Type parameter can't be primitive");
                }
                info.setDefaultValue(type);
            }
            catch (PsiTypeCodeFragment.TypeSyntaxException e) {
                return RefactoringLocalize.changeclasssignatureBadDefaultValue(defaultValue.getText(), getName(info));
            }
            catch (PsiTypeCodeFragment.NoTypeException e) {
                return RefactoringLocalize.changesignatureNoTypeForParameter(getName(info));
            }
        }
        return null;
    }

    private String getName(TypeParameterInfo info) {
        String name = info.isForExistingParameter() ? myOriginalParameters[info.getOldParameterIndex()].getName() : info.getNewName();
        return StringUtil.notNullize(name);
    }

    private final class TypeParametersTable extends RowEditorTable<Item> {
        private TypeParametersTable() {
            super(ChangeClassSignatureDialog.this.myProject, "changeClassSignatureParameters");
        }

        @Override
        @RequiredUIAccess
        protected Item createItem() {
            return new Item(
                new TypeParameterInfo("", null),
                JavaCodeFragmentFactory.getInstance(ChangeClassSignatureDialog.this.myProject)
                    .createTypeCodeFragment("", myClass.getLBrace(), true)
            );
        }

        @Override
        @RequiredUIAccess
        protected ParameterRowEditor createRowEditor(Item item) {
            FormParameterRowEditor editor = new FormParameterRowEditor(ChangeClassSignatureDialog.this.myProject);
            TypeParameterInfo info = item.info();
            PsiTypeCodeFragment defaultValue = item.defaultValue();
            if (defaultValue == null) {
                editor.addText(RefactoringLocalize.columnNameName(), getName(info), JavaFileType.INSTANCE, name -> {
                }).setEnabled(false);
            }
            else {
                editor.addText(RefactoringLocalize.columnNameName(), getName(info), JavaFileType.INSTANCE, info::setNewName);
                editor.addCodeFragment(RefactoringLocalize.columnNameDefaultValue(), defaultValue, JavaFileType.INSTANCE);
            }
            return editor;
        }

        @Override
        @RequiredUIAccess
        protected LocalizeValue getRowPresentation(Item item) {
            String name = getName(item.info());
            PsiTypeCodeFragment defaultValue = item.defaultValue();
            Document document = defaultValue == null
                ? null
                : PsiDocumentManager.getInstance(ChangeClassSignatureDialog.this.myProject).getDocument(defaultValue);
            String type = document == null ? "" : document.getText().trim();
            return type.isEmpty() ? LocalizeValue.of(name) : LocalizeValue.localizeTODO(name + " // default value = " + type);
        }

        @Override
        @RequiredUIAccess
        protected void changed() {
            setErrorText(LocalizeValue.empty());
        }
    }
}
