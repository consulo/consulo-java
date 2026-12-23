/*
 * Copyright 2000-2026 JetBrains s.r.o.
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
package com.intellij.java.impl.refactoring.util;

import com.intellij.java.analysis.impl.refactoring.util.VariableData;
import com.intellij.java.impl.refactoring.ui.TypeSelectorManagerImpl;
import com.intellij.java.language.psi.PsiExpression;
import com.intellij.java.language.psi.PsiNameHelper;
import com.intellij.java.language.psi.PsiType;
import com.intellij.java.language.psi.PsiVariable;
import consulo.annotation.access.RequiredReadAction;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.UnifiedAbstractParameterTablePanel;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.ComboBox;
import consulo.ui.Table;
import consulo.ui.TableItemEditor;
import consulo.ui.ValueComponent;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Parameters table of Java extract refactorings: whether to pass a variable, its type (one of the types it may have) and its name.
 */
public class UnifiedParameterTablePanel extends UnifiedAbstractParameterTablePanel<VariableData> {
    private final Project myProject;
    private final Map<VariableData, PsiType[]> myTypes = new IdentityHashMap<>();

    @RequiredReadAction
    public UnifiedParameterTablePanel(Project project, VariableData[] variableData, PsiElement... scopeElements) {
        super(variableData);
        myProject = project;
        for (int i = 0; i < variableData.length; i++) {
            PsiVariable variable = variableData[i].variable;
            PsiExpression[] occurrences = ParameterTablePanel.findVariableOccurrences(scopeElements, variable);
            TypeSelectorManagerImpl manager = new TypeSelectorManagerImpl(project, variableData[i].type, occurrences, areTypesDirected()) {
                @Override
                protected boolean isUsedAfter() {
                    return UnifiedParameterTablePanel.this.isUsedAfter(variable);
                }
            };
            PsiType[] types = manager.getTypesForAll();
            if (types.length == 0) {
                types = new PsiType[]{variableData[i].type};
            }
            myTypes.put(variableData[i], types);
            PsiType preferred = manager.getPreferredType(types);
            variableData[i].type = preferred != null ? preferred : types[0];
        }
    }

    protected boolean areTypesDirected() {
        return true;
    }

    protected boolean isUsedAfter(PsiVariable variable) {
        return false;
    }

    @Override
    @RequiredUIAccess
    protected void addColumns(Table<VariableData> table) {
        addPassParameterColumn(table);
        addTypeColumn(table);
        addNameColumn(table);
    }

    @RequiredUIAccess
    private void addTypeColumn(Table<VariableData> table) {
        table.addColumn(RefactoringLocalize.columnNameType(), (VariableData data) -> data.type)
            .setRenderer((presentation, item) -> {
                PsiType type = item.getValue();
                if (type != null) {
                    presentation.append(LocalizeValue.of(type.getPresentableText()));
                }
            })
            .setEditor(new TableItemEditor<>() {
                @Override
                @RequiredUIAccess
                public ValueComponent<PsiType> createComponent(VariableData data) {
                    ComboBox<PsiType> comboBox = ComboBox.create(Arrays.asList(getTypes(data)));
                    comboBox.setTextRenderer(type -> type == null ? LocalizeValue.empty() : LocalizeValue.of(type.getPresentableText()));
                    comboBox.setValue(data.type);
                    return comboBox;
                }

                @Override
                @RequiredUIAccess
                public void commit(VariableData data, @Nullable PsiType value) {
                    if (value != null) {
                        data.type = value;
                    }
                    variableChanged(data);
                }

                @Override
                public boolean isEditable(VariableData data) {
                    return data.passAsParameter && getTypes(data).length > 1;
                }
            });
    }

    private PsiType[] getTypes(VariableData data) {
        PsiType[] types = myTypes.get(data);
        return types != null ? types : new PsiType[]{data.type};
    }

    @Override
    protected boolean isValidName(String name) {
        return PsiNameHelper.getInstance(myProject).isIdentifier(name);
    }
}
