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
 */
package com.intellij.java.impl.refactoring.move.moveClassesOrPackages;

import com.intellij.java.impl.refactoring.MoveDestination;
import com.intellij.java.impl.refactoring.PackageWrapper;
import consulo.document.event.DocumentAdapter;
import consulo.document.event.DocumentEvent;
import consulo.ide.util.DirectoryChooserItem;
import consulo.language.editor.ui.awt.EditorComboBox;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiManager;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.util.ModuleUtilCore;
import consulo.module.Module;
import consulo.module.content.ProjectFileIndex;
import consulo.module.content.ProjectRootManager;
import consulo.project.Project;
import consulo.ui.ex.awt.*;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import consulo.util.lang.Comparing;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.util.*;
import java.util.List;
import java.util.function.Consumer;

/**
 * User: anna
 * Date: 9/13/11
 */
public abstract class DestinationFolderComboBox extends ComboboxWithBrowseButton {
  private static final String LEAVE_IN_SAME_SOURCE_ROOT = "Leave in same source root";
  private static final DirectoryChooserItem NULL_WRAPPER = new DirectoryChooserItem(null, null);
  private PsiDirectory myInitialTargetDirectory;
  private VirtualFile[] mySourceRoots;

  public DestinationFolderComboBox() {
    super(new ComboBoxWithWidePopup());
  }

  public abstract String getTargetPackage();

  protected boolean reportBaseInTestSelectionInSource() {
    return false;
  }

  protected boolean reportBaseInSourceSelectionInTest() {
    return false;
  }

  public void setData(Project project,
                      PsiDirectory initialTargetDirectory,
                      EditorComboBox editorComboBox) {
    setData(project, initialTargetDirectory, new Consumer<String>() {
      @Override
      public void accept(String s) {
      }
    }, editorComboBox);
  }

  public void setData(final Project project,
                      final PsiDirectory initialTargetDirectory,
                      final Consumer<String> errorMessageUpdater, EditorComboBox editorComboBox) {
    myInitialTargetDirectory = initialTargetDirectory;
    mySourceRoots = ProjectRootManager.getInstance(project).getContentSourceRoots();
    new ComboboxSpeedSearch(getComboBox()) {
      @Override
      protected String getElementText(Object element) {
        if (element == NULL_WRAPPER) return LEAVE_IN_SAME_SOURCE_ROOT;
        if (element instanceof DirectoryChooserItem) {
          VirtualFile virtualFile = ((DirectoryChooserItem) element).getDirectory().getVirtualFile();
          Module module = ModuleUtilCore.findModuleForFile(virtualFile, project);
          if (module != null) {
            return module.getName();
          }
        }
        return super.getElementText(element);
      }
    };
    final ProjectFileIndex fileIndex = ProjectRootManager.getInstance(project).getFileIndex();
    getComboBox().setRenderer(new ListCellRendererWrapper<DirectoryChooserItem>() {
      @Override
      public void customize(JList list,
                            DirectoryChooserItem itemWrapper,
                            int index,
                            boolean selected,
                            boolean hasFocus) {
        if (itemWrapper != NULL_WRAPPER && itemWrapper != null) {
          setIcon(TargetAWT.to(itemWrapper.getIcon()));

          setText(itemWrapper.getRelativeToProjectPath());
        } else {
          setText(LEAVE_IN_SAME_SOURCE_ROOT);
        }
      }
    });
    final VirtualFile initialSourceRoot =
        initialTargetDirectory != null ? fileIndex.getSourceRootForFile(initialTargetDirectory.getVirtualFile()) : null;
    final VirtualFile[] selection = new VirtualFile[]{initialSourceRoot};
    addActionListener(new ActionListener() {
      @Override
      public void actionPerformed(ActionEvent e) {
        PackageWrapper targetPackage = new PackageWrapper(PsiManager.getInstance(project), getTargetPackage());
        MoveClassesOrPackagesUtil.chooseSourceRootAsync(targetPackage, mySourceRoots, initialTargetDirectory)
            .whenComplete((root, error) -> {
              if (root != null) {
                selectSourceRoot(root, fileIndex, project, errorMessageUpdater);
              }
            });
      }
    });

    editorComboBox.addDocumentListener(new DocumentAdapter() {
      @Override
      public void documentChanged(DocumentEvent e) {
        JComboBox comboBox = getComboBox();
        DirectoryChooserItem selectedItem = (DirectoryChooserItem) comboBox.getSelectedItem();
        setComboboxModel(comboBox, selectedItem != null && selectedItem != NULL_WRAPPER ? fileIndex.getSourceRootForFile(selectedItem.getDirectory().getVirtualFile()) : initialSourceRoot, selection[0], fileIndex, mySourceRoots, project, false, errorMessageUpdater);
      }
    });
    setComboboxModel(getComboBox(), initialSourceRoot, selection[0], fileIndex, mySourceRoots, project, false, errorMessageUpdater);
    getComboBox().addActionListener(new ActionListener() {
      @Override
      public void actionPerformed(ActionEvent e) {
        Object selectedItem = getComboBox().getSelectedItem();
        updateErrorMessage(errorMessageUpdater, fileIndex, selectedItem);
        if (selectedItem instanceof DirectoryChooserItem && selectedItem != NULL_WRAPPER) {
          PsiDirectory directory = ((DirectoryChooserItem) selectedItem).getDirectory();
          if (directory != null) {
            selection[0] = fileIndex.getSourceRootForFile(directory.getVirtualFile());
          }
        }
      }
    });
  }

  private void selectSourceRoot(VirtualFile root, ProjectFileIndex fileIndex, Project project, Consumer<String> errorMessageUpdater) {
    ComboBoxModel model = getComboBox().getModel();
    for (int i = 0; i < model.getSize(); i++) {
      DirectoryChooserItem item = (DirectoryChooserItem) model.getElementAt(i);
      if (item != NULL_WRAPPER && Comparing.equal(fileIndex.getSourceRootForFile(item.getDirectory().getVirtualFile()), root)) {
        getComboBox().setSelectedItem(item);
        getComboBox().repaint();
        return;
      }
    }
    setComboboxModel(getComboBox(), root, root, fileIndex, mySourceRoots, project, true, errorMessageUpdater);
  }

  @Nullable
  public MoveDestination selectDirectory(PackageWrapper targetPackage, boolean showChooserWhenDefault) {
    DirectoryChooserItem selectedItem = (DirectoryChooserItem) getComboBox().getSelectedItem();
    if (selectedItem == null || selectedItem == NULL_WRAPPER) {
      return new MultipleRootsMoveDestination(targetPackage);
    }
    PsiDirectory selectedPsiDirectory = selectedItem.getDirectory();
    VirtualFile selectedDestination = selectedPsiDirectory.getVirtualFile();
    if (showChooserWhenDefault &&
        myInitialTargetDirectory != null && Comparing.equal(selectedDestination, myInitialTargetDirectory.getVirtualFile()) &&
        mySourceRoots.length > 1) {
      selectedDestination = MoveClassesOrPackagesUtil.chooseSourceRoot(targetPackage, mySourceRoots, myInitialTargetDirectory);
    }
    if (selectedDestination == null) return null;
    return new AutocreatingSingleSourceRootMoveDestination(targetPackage, selectedDestination);
  }

  private void updateErrorMessage(Consumer<String> updateErrorMessage, ProjectFileIndex fileIndex, Object selectedItem) {
    updateErrorMessage.accept(null);
    if (myInitialTargetDirectory != null && selectedItem instanceof DirectoryChooserItem && selectedItem != NULL_WRAPPER) {
      PsiDirectory directory = ((DirectoryChooserItem) selectedItem).getDirectory();
      boolean isSelectionInTestSourceContent = fileIndex.isInTestSourceContent(directory.getVirtualFile());
      boolean inTestSourceContent = fileIndex.isInTestSourceContent(myInitialTargetDirectory.getVirtualFile());
      if (isSelectionInTestSourceContent != inTestSourceContent) {
        if (inTestSourceContent && reportBaseInTestSelectionInSource()) {
          updateErrorMessage.accept("Source root is selected while the test root is expected");
        }

        if (isSelectionInTestSourceContent && reportBaseInSourceSelectionInTest()) {
          updateErrorMessage.accept("Test root is selected while the source root is expected");
        }
      }
    }
  }

  private void setComboboxModel(JComboBox comboBox,
                                VirtualFile initialTargetDirectorySourceRoot,
                                VirtualFile oldSelection,
                                ProjectFileIndex fileIndex,
                                VirtualFile[] sourceRoots,
                                Project project,
                                boolean forceIncludeAll,
                                Consumer<String> updateErrorMessage) {
    DirectoryItems directoryItems = buildItems(project, getTargetPackage(), initialTargetDirectorySourceRoot, oldSelection, fileIndex, sourceRoots, forceIncludeAll);
    List<DirectoryChooserItem> items = directoryItems.items();
    DirectoryChooserItem selection = directoryItems.selection();
    ComboBoxModel model = comboBox.getModel();
    if (model instanceof CollectionComboBoxModel) {
      boolean sameModel = model.getSize() == items.size();
      if (sameModel) {
        for (int i = 0; i < items.size(); i++) {
          DirectoryChooserItem oldItem = (DirectoryChooserItem) model.getElementAt(i);
          DirectoryChooserItem itemWrapper = items.get(i);
          if (!areItemsEquivalent(oldItem, itemWrapper)) {
            sameModel = false;
            break;
          }
        }
      }
      if (sameModel) {
        if (areItemsEquivalent((DirectoryChooserItem) comboBox.getSelectedItem(), selection)) {
          return;
        }
      }
    }
    updateErrorMessage(updateErrorMessage, fileIndex, selection);
    comboBox.setModel(new CollectionComboBoxModel(items, selection));

    Component root = SwingUtilities.getRoot(comboBox);
    if (root instanceof Window) {
      Dimension preferredSize = root.getPreferredSize();
      if (preferredSize.getWidth() > root.getSize().getWidth()) {
        root.setSize(preferredSize);
      }
    }
  }

  /**
   * The directories a class of the package can go to, one per source root, and the one to preselect.
   */
  public record DirectoryItems(List<DirectoryChooserItem> items, @Nullable DirectoryChooserItem selection) {
  }

  /**
   * The item meaning "leave in the same source root".
   */
  public static boolean isLeaveInSameSourceRoot(@Nullable DirectoryChooserItem item) {
    return item == NULL_WRAPPER;
  }

  public static String getLeaveInSameSourceRootText() {
    return LEAVE_IN_SAME_SOURCE_ROOT;
  }

  public static DirectoryItems buildItems(Project project,
                                          String targetPackage,
                                          @Nullable VirtualFile initialTargetDirectorySourceRoot,
                                          @Nullable VirtualFile oldSelection,
                                          ProjectFileIndex fileIndex,
                                          VirtualFile[] sourceRoots,
                                          boolean forceIncludeAll) {
    LinkedHashSet<PsiDirectory> targetDirectories = new LinkedHashSet<PsiDirectory>();
    HashMap<PsiDirectory, String> pathsToCreate = new HashMap<PsiDirectory, String>();
    MoveClassesOrPackagesUtil
        .buildDirectoryList(new PackageWrapper(PsiManager.getInstance(project), targetPackage), sourceRoots, targetDirectories, pathsToCreate);
    if (!forceIncludeAll && targetDirectories.size() > pathsToCreate.size()) {
      targetDirectories.removeAll(pathsToCreate.keySet());
    }
    ArrayList<DirectoryChooserItem> items = new ArrayList<DirectoryChooserItem>();
    DirectoryChooserItem initial = null;
    DirectoryChooserItem oldOne = null;
    for (PsiDirectory targetDirectory : targetDirectories) {
      DirectoryChooserItem itemWrapper = new DirectoryChooserItem(targetDirectory, pathsToCreate.get(targetDirectory));
      items.add(itemWrapper);
      VirtualFile sourceRootForFile = fileIndex.getSourceRootForFile(targetDirectory.getVirtualFile());
      if (Comparing.equal(sourceRootForFile, initialTargetDirectorySourceRoot)) {
        initial = itemWrapper;
      } else if (Comparing.equal(sourceRootForFile, oldSelection)) {
        oldOne = itemWrapper;
      }
    }
    items.add(NULL_WRAPPER);
    DirectoryChooserItem selection = chooseSelection(initialTargetDirectorySourceRoot, fileIndex, items, initial, oldOne);
    items.sort((o1, o2) -> {
      if (o1 == NULL_WRAPPER) return -1;
      if (o2 == NULL_WRAPPER) return 1;
      return o1.getRelativeToProjectPath().compareToIgnoreCase(o2.getRelativeToProjectPath());
    });
    return new DirectoryItems(items, selection);
  }

  /**
   * Where a class of the package goes for the chosen item - every source root for "leave in the same source root".
   */
  public static MoveDestination selectDirectory(@Nullable DirectoryChooserItem selectedItem, PackageWrapper targetPackage) {
    if (selectedItem == null || selectedItem == NULL_WRAPPER) {
      return new MultipleRootsMoveDestination(targetPackage);
    }
    return new AutocreatingSingleSourceRootMoveDestination(targetPackage, selectedItem.getDirectory().getVirtualFile());
  }

  private static @Nullable DirectoryChooserItem chooseSelection(@Nullable VirtualFile initialTargetDirectorySourceRoot,
                                                              ProjectFileIndex fileIndex,
                                                              ArrayList<DirectoryChooserItem> items,
                                                              DirectoryChooserItem initial,
                                                              DirectoryChooserItem oldOne) {
    if (initial != null || ((initialTargetDirectorySourceRoot == null || items.size() > 2) && items.contains(NULL_WRAPPER)) || items.isEmpty()) {
      return initial;
    } else {
      if (oldOne != null) {
        return oldOne;
      } else if (initialTargetDirectorySourceRoot != null) {
        boolean inTest = fileIndex.isInTestSourceContent(initialTargetDirectorySourceRoot);
        for (DirectoryChooserItem item : items) {
          PsiDirectory directory = item.getDirectory();
          if (directory != null) {
            VirtualFile virtualFile = directory.getVirtualFile();
            if (fileIndex.isInTestSourceContent(virtualFile) == inTest) {
              return item;
            }
          }
        }
      }
    }
    return items.get(0);
  }

  private static boolean areItemsEquivalent(DirectoryChooserItem oItem, DirectoryChooserItem itemWrapper) {
    if (oItem == NULL_WRAPPER || itemWrapper == NULL_WRAPPER) {
      if (oItem != itemWrapper) {
        return false;
      }
      return true;
    }
    if (oItem == null) return itemWrapper == null;
    if (itemWrapper == null) return false;
    if (oItem.getDirectory() != itemWrapper.getDirectory()) {
      return false;
    }
    return true;
  }

  public static boolean isAccessible(Project project,
                                     VirtualFile virtualFile,
                                     VirtualFile targetVirtualFile) {
    boolean inTestSourceContent = ProjectRootManager.getInstance(project).getFileIndex().isInTestSourceContent(virtualFile);
    Module module = ModuleUtilCore.findModuleForFile(virtualFile, project);
    if (targetVirtualFile != null &&
        module != null &&
        !GlobalSearchScope.moduleWithDependenciesAndLibrariesScope(module, inTestSourceContent).contains(targetVirtualFile)) {
      return false;
    }
    return true;
  }
}
