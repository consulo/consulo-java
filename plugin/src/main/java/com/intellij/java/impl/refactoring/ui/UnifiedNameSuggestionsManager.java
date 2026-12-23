/*
 * Copyright 2013-2026 consulo.io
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
package com.intellij.java.impl.refactoring.ui;

import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.PsiType;
import consulo.language.editor.refactoring.rename.SuggestedNameInfo;
import consulo.language.editor.refactoring.ui.NameSuggestionsBox;
import consulo.language.editor.ui.EditorComboBox;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.ComboBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The uni UI counterpart of {@link NameSuggestionsManager} and the {@link TypeSelector} it watches: a type combo box
 * over the types of a {@link TypeSelectorManagerImpl} and a name field whose suggestions follow the selected type.
 */
public class UnifiedNameSuggestionsManager {
    private final TypeSelectorManagerImpl myTypeSelectorManager;
    private final NameSuggestionsGenerator myGenerator;
    private final Map<PsiType, SuggestedNameInfo> myTypesToSuggestions = new HashMap<>();
    private final MutableFlatDataModel<PsiType> myTypes = FlatDataModel.of(List.of());
    private final ComboBox<PsiType> myTypeField;
    private final EditorComboBox myNameField;

    @RequiredUIAccess
    public UnifiedNameSuggestionsManager(Project project, TypeSelectorManagerImpl typeSelectorManager, NameSuggestionsGenerator generator) {
        myTypeSelectorManager = typeSelectorManager;
        myGenerator = generator;

        myTypeField = ComboBox.create(myTypes);
        myTypeField.setTextRenderer(type -> type == null ? LocalizeValue.empty() : LocalizeValue.of(type.getPresentableText()));
        // the name box starts with the suggestions for the first type: text set before it is shown is what it selects
        PsiType initialType = getInitialType();
        List<String> initialNames = initialType == null
            ? List.of()
            : List.of(myTypesToSuggestions.computeIfAbsent(initialType, myGenerator::getSuggestedNameInfo).names);
        myNameField = NameSuggestionsBox.createComboBox(project, initialNames, JavaFileType.INSTANCE);

        myTypeField.addValueListener(event -> {
            PsiType type = event.getValue();
            if (type != null) {
                updateSuggestions(type);
            }
        });
        updateTypes();
    }

    private @Nullable PsiType getInitialType() {
        PsiType[] types = myTypeSelectorManager.getCurrentTypes();
        if (types.length == 0) {
            types = myTypeSelectorManager.getTypesForAll();
        }
        if (types.length == 0) {
            return myTypeSelectorManager.getDefaultType();
        }
        PsiType preferred = myTypeSelectorManager.getPreferredType(types);
        return preferred != null ? preferred : types[0];
    }

    public ComboBox<PsiType> getTypeField() {
        return myTypeField;
    }

    public EditorComboBox getNameField() {
        return myNameField;
    }

    public String getEnteredName() {
        String name = myNameField.getValue();
        return name == null ? "" : name;
    }

    public @Nullable PsiType getSelectedType() {
        PsiType type = myTypeField.getValue();
        return type == null ? myTypeSelectorManager.getDefaultType() : type;
    }

    /**
     * Takes the types for the occurrences chosen last with {@link TypeSelectorManagerImpl#setAllOccurrences(boolean)}.
     */
    @RequiredUIAccess
    public void updateTypes() {
        PsiType[] types = myTypeSelectorManager.getCurrentTypes();
        myTypes.removeAll();
        for (PsiType type : types) {
            myTypes.add(type);
        }
        if (types.length == 0) {
            return;
        }
        PsiType preferred = myTypeSelectorManager.getPreferredType(types);
        PsiType selected = preferred != null ? preferred : types[0];
        myTypeField.setValue(selected);
        updateSuggestions(selected);
    }

    /**
     * Records the chosen name and type for the next suggestions.
     */
    public void nameSelected() {
        PsiType type = getSelectedType();
        SuggestedNameInfo nameInfo = type == null ? null : myTypesToSuggestions.get(type);
        if (nameInfo != null) {
            nameInfo.nameChosen(getEnteredName());
        }
        if (type != null) {
            myTypeSelectorManager.typeSelected(type);
        }
    }

    /**
     * Swaps the drop-down to the suggestions for the type; the entered name stays, unless there is none yet.
     */
    @RequiredUIAccess
    private void updateSuggestions(PsiType type) {
        SuggestedNameInfo nameInfo = myTypesToSuggestions.computeIfAbsent(type, myGenerator::getSuggestedNameInfo);
        List<String> names = List.of(nameInfo.names);
        String enteredName = getEnteredName();
        myNameField.setItems(names);
        if (enteredName.trim().isEmpty() && !names.isEmpty()) {
            myNameField.setValue(names.get(0));
        }
        else {
            myNameField.setValue(enteredName);
        }
    }
}
