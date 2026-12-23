/*
 * Copyright 2000-2012 JetBrains s.r.o.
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
 */package com.intellij.java.impl.refactoring.move.moveClassesOrPackages;

import com.intellij.java.impl.refactoring.MoveDestination;
import com.intellij.java.impl.refactoring.PackageWrapper;
import consulo.ide.impl.idea.ide.util.DirectoryChooser;
import consulo.language.psi.PsiDirectory;
import consulo.module.content.ProjectFileIndex;
import consulo.module.content.ProjectRootManager;
import consulo.project.Project;
import consulo.ui.ComboBox;
import consulo.ui.ValueComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * The source root a class of the target package goes to - the uni UI counterpart of {@link DestinationFolderComboBox},
 * without its button that chooses any source root.
 */
public abstract class UnifiedDestinationFolderComboBox {
    private final MutableFlatDataModel<DirectoryChooser.ItemWrapper> myModel = FlatDataModel.of(List.of());
    private final ComboBox<DirectoryChooser.ItemWrapper> myComboBox;
    private @Nullable VirtualFile mySelectedRoot;

    @RequiredUIAccess
    public UnifiedDestinationFolderComboBox() {
        myComboBox = ComboBox.create(myModel);
    }

    public abstract String getTargetPackage();

    public ComboBox<DirectoryChooser.ItemWrapper> getComponent() {
        return myComboBox;
    }

    /**
     * Fills the choice, and fills it again whenever the package changes.
     */
    @RequiredUIAccess
    public void setData(Project project, @Nullable PsiDirectory initialTargetDirectory, ValueComponent<String> packageField) {
        ProjectFileIndex fileIndex = ProjectRootManager.getInstance(project).getFileIndex();
        VirtualFile[] sourceRoots = ProjectRootManager.getInstance(project).getContentSourceRoots();
        VirtualFile initialSourceRoot =
            initialTargetDirectory != null ? fileIndex.getSourceRootForFile(initialTargetDirectory.getVirtualFile()) : null;
        mySelectedRoot = initialSourceRoot;

        myComboBox.setRenderer((presentation, item) -> {
            DirectoryChooser.ItemWrapper itemWrapper = item.getValue();
            if (itemWrapper == null || DestinationFolderComboBox.isLeaveInSameSourceRoot(itemWrapper)) {
                presentation.append(DestinationFolderComboBox.getLeaveInSameSourceRootText());
            }
            else {
                presentation.withIcon(itemWrapper.getIcon(fileIndex));
                presentation.append(itemWrapper.getRelativeToProjectPath());
            }
        });
        myComboBox.addValueListener(event -> {
            DirectoryChooser.ItemWrapper itemWrapper = event.getValue();
            if (itemWrapper != null && !DestinationFolderComboBox.isLeaveInSameSourceRoot(itemWrapper)) {
                PsiDirectory directory = itemWrapper.getDirectory();
                if (directory != null) {
                    mySelectedRoot = fileIndex.getSourceRootForFile(directory.getVirtualFile());
                }
            }
        });
        packageField.addValueListener(event -> fill(project, initialSourceRoot, fileIndex, sourceRoots));
        fill(project, initialSourceRoot, fileIndex, sourceRoots);
    }

    @RequiredUIAccess
    private void fill(Project project, @Nullable VirtualFile initialSourceRoot, ProjectFileIndex fileIndex, VirtualFile[] sourceRoots) {
        DirectoryChooser.ItemWrapper selectedItem = myComboBox.getValue();
        VirtualFile selectedRoot = selectedItem != null && !DestinationFolderComboBox.isLeaveInSameSourceRoot(selectedItem)
            && selectedItem.getDirectory() != null
            ? fileIndex.getSourceRootForFile(selectedItem.getDirectory().getVirtualFile())
            : initialSourceRoot;
        DestinationFolderComboBox.DirectoryItems items =
            DestinationFolderComboBox.buildItems(project, getTargetPackage(), selectedRoot, mySelectedRoot, fileIndex, sourceRoots, false);
        myModel.replaceAll(items.items());
        myComboBox.setValue(items.selection());
    }

    public MoveDestination selectDirectory(PackageWrapper targetPackage) {
        return DestinationFolderComboBox.selectDirectory(myComboBox.getValue(), targetPackage);
    }
}
