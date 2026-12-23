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
package com.intellij.java.impl.refactoring.copy;

import com.intellij.java.impl.refactoring.MoveDestination;
import com.intellij.java.impl.refactoring.move.moveClassesOrPackages.MoveDirectoryWithClassesProcessor;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.externalService.statistic.FeatureUsageTracker;
import consulo.ide.impl.idea.codeInsight.actions.OptimizeImportsProcessor;
import consulo.java.impl.util.JavaProjectRootsUtil;
import consulo.language.editor.refactoring.copy.CopyFilesOrDirectoriesDialog;
import consulo.language.editor.refactoring.copy.CopyFilesOrDirectoriesHandler;
import consulo.language.editor.refactoring.copy.CopyHandler;
import consulo.language.editor.refactoring.copy.CopyHandlerDelegateBase;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.util.CommonRefactoringUtil;
import consulo.language.editor.util.EditorHelper;
import consulo.language.psi.*;
import consulo.language.psi.scope.LocalSearchScope;
import consulo.language.psi.search.ReferencesSearch;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.module.content.ProjectRootManager;
import consulo.project.Project;
import consulo.project.ui.wm.ToolWindowManager;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awt.Messages;
import consulo.ui.ex.awt.UIUtil;
import consulo.undoRedo.CommandProcessor;
import consulo.util.collection.ArrayUtil;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

@ExtensionImpl(order = "before copyFilesOrDirectories")
public class CopyClassesHandler extends CopyHandlerDelegateBase {
    private static final Logger LOG = Logger.getInstance(CopyClassesHandler.class);

    @Override
    @RequiredReadAction
    public boolean forbidToClone(PsiElement[] elements, boolean fromUpdate) {
        Map<PsiFile, PsiClass[]> fileMap = convertToTopLevelClasses(elements, fromUpdate, null, null);
        if (fileMap != null && fileMap.size() == 1) {
            PsiClass[] psiClasses = fileMap.values().iterator().next();
            return psiClasses != null && psiClasses.length > 1;
        }
        return true;
    }

    @Override
    @RequiredReadAction
    public boolean canCopy(PsiElement[] elements, boolean fromUpdate) {
        return canCopyClass(fromUpdate, elements);
    }

    @RequiredReadAction
    public static boolean canCopyClass(PsiElement... elements) {
        return canCopyClass(false, elements);
    }

    @RequiredReadAction
    public static boolean canCopyClass(boolean fromUpdate, PsiElement... elements) {
        if (fromUpdate && elements.length > 0 && elements[0] instanceof PsiDirectory) {
            return true;
        }
        return convertToTopLevelClasses(elements, fromUpdate, null, null) != null;
    }

    @Nullable
    @RequiredReadAction
    private static Map<PsiFile, PsiClass[]> convertToTopLevelClasses(
        PsiElement[] elements,
        boolean fromUpdate,
        String relativePath,
        Map<PsiFile, String> relativeMap
    ) {
        Map<PsiFile, PsiClass[]> result = new HashMap<>();
        for (PsiElement element : elements) {
            PsiElement navigationElement = element.getNavigationElement();
            LOG.assertTrue(navigationElement != null, element);
            PsiFile containingFile = navigationElement.getContainingFile();
            if (!(containingFile instanceof PsiClassOwner && JavaProjectRootsUtil.isOutsideSourceRoot(containingFile))) {
                PsiClass[] topLevelClasses = getTopLevelClasses(element);
                if (topLevelClasses == null) {
                    if (element instanceof PsiDirectory directory) {
                        if (!fromUpdate) {
                            String name = directory.getName();
                            String path = relativePath != null ? (relativePath.length() > 0 ? (relativePath + "/") : "") + name : null;
                            Map<PsiFile, PsiClass[]> map = convertToTopLevelClasses(element.getChildren(), fromUpdate, path, relativeMap);
                            if (map == null) {
                                return null;
                            }
                            for (Map.Entry<PsiFile, PsiClass[]> entry : map.entrySet()) {
                                fillResultsMap(result, entry.getKey(), entry.getValue());
                            }
                        }
                        continue;
                    }
                    if (!(element instanceof PsiFileSystemItem)) {
                        return null;
                    }
                }
                fillResultsMap(result, containingFile, topLevelClasses);
                if (relativeMap != null) {
                    relativeMap.put(containingFile, relativePath);
                }
            }
        }
        if (result.isEmpty()) {
            return null;
        }
        else {
            boolean hasClasses = false;
            for (PsiClass[] classes : result.values()) {
                if (classes != null) {
                    hasClasses = true;
                    break;
                }
            }
            return hasClasses ? result : null;
        }
    }

    @Nullable
    private static String normalizeRelativeMap(Map<PsiFile, String> relativeMap) {
        String vector = null;
        for (String relativePath : relativeMap.values()) {
            if (vector == null) {
                vector = relativePath;
            }
            else if (vector.startsWith(relativePath + "/")) {
                vector = relativePath;
            }
            else if (!relativePath.startsWith(vector + "/") && !relativePath.equals(vector)) {
                return null;
            }
        }
        if (vector != null) {
            for (PsiFile psiFile : relativeMap.keySet()) {
                String path = relativeMap.get(psiFile);
                relativeMap.put(psiFile, path.equals(vector) ? "" : path.substring(vector.length() + 1));
            }
        }
        return vector;
    }

    private static void fillResultsMap(Map<PsiFile, PsiClass[]> result, PsiFile containingFile, PsiClass[] topLevelClasses) {
        PsiClass[] classes = result.get(containingFile);
        if (topLevelClasses != null) {
            if (classes != null) {
                topLevelClasses = ArrayUtil.mergeArrays(classes, topLevelClasses, PsiClass.ARRAY_FACTORY);
            }
            result.put(containingFile, topLevelClasses);
        }
        else {
            result.put(containingFile, classes);
        }
    }

    @Override
    @RequiredUIAccess
    public void doCopy(PsiElement[] elements, PsiDirectory defaultTargetDirectory) {
        FeatureUsageTracker.getInstance().triggerFeatureUsed("refactoring.copyClass");
        Map<PsiFile, String> relativePathsMap = new HashMap<>();
        final Map<PsiFile, PsiClass[]> classes = convertToTopLevelClasses(elements, false, "", relativePathsMap);
        assert classes != null;
        if (defaultTargetDirectory == null) {
            PsiFile psiFile = classes.keySet().iterator().next();
            defaultTargetDirectory = psiFile.getContainingDirectory();
            LOG.assertTrue(defaultTargetDirectory != null, psiFile);
        }
        else {
            Project project = defaultTargetDirectory.getProject();
            VirtualFile sourceRootForFile = ProjectRootManager.getInstance(project).getFileIndex()
                .getSourceRootForFile(defaultTargetDirectory.getVirtualFile());
            if (sourceRootForFile == null) {
                List<PsiElement> files = new ArrayList<>();
                for (PsiElement element : elements) {
                    PsiFile containingFile = element.getContainingFile();
                    if (containingFile != null) {
                        files.add(containingFile);
                    }
                    else if (element instanceof PsiDirectory) {
                        files.add(element);
                    }
                }
                CopyFilesOrDirectoriesHandler.copyAsFiles(files.toArray(new PsiElement[files.size()]), defaultTargetDirectory, project);
                return;
            }
        }
        Project project = defaultTargetDirectory.getProject();
        Object targetDirectory = null;
        String className = null;
        if (copyOneClass(classes)) {
            final String commonPath =
                ArrayUtil.find(elements, classes.values().iterator().next()) == -1 ? normalizeRelativeMap(relativePathsMap) : null;
            CopyClassDialog dialog = new CopyClassDialog(classes.values().iterator().next()[0], defaultTargetDirectory, project, false) {
                @Override
                protected String getQualifiedName() {
                    if (commonPath != null && !commonPath.isEmpty()) {
                        return StringUtil.getQualifiedName(super.getQualifiedName(), commonPath.replaceAll("/", "."));
                    }
                    return super.getQualifiedName();
                }
            };
            dialog.setTitle(RefactoringLocalize.copyHandlerCopyClass());
            dialog.show();
            if (dialog.isOK()) {
                targetDirectory = dialog.getTargetDirectory();
                className = dialog.getClassName();
                if (className == null || className.length() == 0) {
                    return;
                }
            }
        }
        else {
            if (project.getApplication().isUnitTestMode()) {
                targetDirectory = defaultTargetDirectory;
            }
            else {
                CopyFilesOrDirectoriesHandler.resolveDirectoryAsync(defaultTargetDirectory).whenComplete((resolved, error) -> {
                    if (error != null) {
                        LOG.error(error);
                        return;
                    }
                    if (resolved != null) {
                        showCopyFilesDialog(project, classes, relativePathsMap, resolved);
                    }
                });
                return;
            }
        }
        if (targetDirectory != null) {
            copyClassesImpl(
                className,
                project,
                classes,
                relativePathsMap,
                targetDirectory,
                defaultTargetDirectory,
                RefactoringLocalize.copyHandlerCopyClass(),
                false
            );
        }
    }

    @RequiredUIAccess
    private static void showCopyFilesDialog(
        Project project,
        Map<PsiFile, PsiClass[]> classes,
        Map<PsiFile, String> relativePathsMap,
        PsiDirectory defaultTargetDirectory
    ) {
        PsiElement[] files = PsiUtilCore.toPsiFileArray(classes.keySet());
        if (classes.keySet().size() == 1) {
            //do not choose a new name for a file when multiple classes exist in one file
            PsiClass[] psiClasses = classes.values().iterator().next();
            if (psiClasses != null) {
                files = psiClasses;
            }
        }
        CopyFilesOrDirectoriesDialog dialog = new CopyFilesOrDirectoriesDialog(files, defaultTargetDirectory, project, false);
        dialog.showAsync().whenComplete((copy, error) -> {
            PsiDirectory chosenDirectory = dialog.getTargetDirectory();
            if (Boolean.TRUE.equals(copy) && chosenDirectory != null) {
                copyClassesImpl(
                    dialog.getNewName(),
                    project,
                    classes,
                    relativePathsMap,
                    chosenDirectory,
                    defaultTargetDirectory,
                    RefactoringLocalize.copyHandlerCopyClass(),
                    false
                );
            }
        });
    }

    private static boolean copyOneClass(Map<PsiFile, PsiClass[]> classes) {
        if (classes.size() == 1) {
            PsiClass[] psiClasses = classes.values().iterator().next();
            return psiClasses != null && psiClasses.length == 1;
        }
        return false;
    }

    @Override
    @RequiredUIAccess
    public void doClone(PsiElement element) {
        FeatureUsageTracker.getInstance().triggerFeatureUsed("refactoring.copyClass");
        PsiClass[] classes = getTopLevelClasses(element);
        if (classes == null) {
            CopyFilesOrDirectoriesHandler.doCloneFile(element);
            return;
        }
        Project project = element.getProject();

        CopyClassDialog dialog = new CopyClassDialog(classes[0], null, project, true);
        dialog.setTitle(RefactoringLocalize.copyHandlerCloneClass());
        dialog.show();
        if (dialog.isOK()) {
            String className = dialog.getClassName();
            PsiDirectory targetDirectory = element.getContainingFile().getContainingDirectory();
            copyClassesImpl(
                className,
                project,
                Collections.singletonMap(classes[0].getContainingFile(), classes),
                null,
                targetDirectory,
                targetDirectory,
                RefactoringLocalize.copyHandlerCloneClass(),
                true
            );
        }
    }

    @RequiredUIAccess
    private static void copyClassesImpl(
        String copyClassName,
        Project project,
        Map<PsiFile, PsiClass[]> classes,
        Map<PsiFile, String> map,
        Object targetDirectory,
        PsiDirectory defaultTargetDirectory,
        LocalizeValue commandName,
        boolean selectInActivePanel
    ) {
        // the questions about files already in the target are asked before the copy starts; the deletes of overwritten
        // files and the copy share a command group, so they are undone together
        PsiDirectory existingTarget = targetDirectory instanceof PsiDirectory directory ? directory
            : ((MoveDestination) targetDirectory).getTargetIfExists(defaultTargetDirectory);
        Object commandGroup = new Object();
        askAboutExistingFiles(classes, map, copyClassName, existingTarget, commandGroup).whenComplete((skipped, error) -> {
            if (error != null) {
                LOG.error(error);
                return;
            }
            copyClassesInCommand(
                copyClassName,
                project,
                classes,
                map,
                targetDirectory,
                defaultTargetDirectory,
                commandName,
                selectInActivePanel,
                skipped,
                commandGroup
            );
        });
    }

    @RequiredUIAccess
    private static void copyClassesInCommand(
        String copyClassName,
        Project project,
        Map<PsiFile, PsiClass[]> classes,
        Map<PsiFile, String> map,
        Object targetDirectory,
        PsiDirectory defaultTargetDirectory,
        LocalizeValue commandName,
        boolean selectInActivePanel,
        Set<PsiFile> skipped,
        Object commandGroup
    ) {
        boolean[] result = new boolean[]{false};
        CommandProcessor processor = CommandProcessor.getInstance();
        processor.newCommand()
            .project(project)
            .name(commandName)
            .groupId(commandGroup)
            .inWriteAction()
            .run(() -> {
                try {
                    PsiDirectory target = targetDirectory instanceof PsiDirectory directory ? directory
                        : ((MoveDestination) targetDirectory).getTargetDirectory(defaultTargetDirectory);
                    PsiElement newElement = doCopyClasses(classes, map, copyClassName, target, project, skipped);
                    if (newElement != null) {
                        CopyHandler.updateSelectionInActiveProjectView(newElement, project, selectInActivePanel);
                        EditorHelper.openInEditorAsync(newElement);

                        result[0] = true;
                    }
                }
                catch (IncorrectOperationException ex) {
                    project.getApplication().invokeLater(() -> Messages.showMessageDialog(
                        project,
                        ex.getMessage(),
                        RefactoringLocalize.errorTitle().get(),
                        UIUtil.getErrorIcon()
                    ));
                }
            });

        if (result[0]) {
            ToolWindowManager.getInstance(project).invokeLater(() -> ToolWindowManager.getInstance(project).activateEditorComponent());
        }
    }

    @Nullable
    @RequiredWriteAction
    public static PsiElement doCopyClasses(
        Map<PsiFile, PsiClass[]> fileToClasses,
        String copyClassName,
        PsiDirectory targetDirectory,
        Project project
    ) throws IncorrectOperationException {
        return doCopyClasses(fileToClasses, null, copyClassName, targetDirectory, project);
    }

    @Nullable
    @RequiredWriteAction
    public static PsiElement doCopyClasses(
        Map<PsiFile, PsiClass[]> fileToClasses,
        @Nullable Map<PsiFile, String> map,
        String copyClassName,
        PsiDirectory targetDirectory,
        Project project
    ) throws IncorrectOperationException {
        return doCopyClasses(fileToClasses, map, copyClassName, targetDirectory, project, Set.of());
    }

    /**
     * Asks, in the order the copy goes, about each file whose name is already taken in the target directory. A class file
     * the user skips ends the copy, so nothing after it is asked about.
     *
     * @param targetDirectory the target directory when it exists already
     * @return the files not to copy
     */
    @RequiredUIAccess
    private static CompletableFuture<Set<PsiFile>> askAboutExistingFiles(
        Map<PsiFile, PsiClass[]> fileToClasses,
        @Nullable Map<PsiFile, String> map,
        String copyClassName,
        @Nullable PsiDirectory targetDirectory,
        Object commandGroup
    ) {
        Set<PsiFile> skipped = new HashSet<>();
        if (targetDirectory == null) {
            return CompletableFuture.completedFuture(skipped);
        }
        List<PsiFile> classFiles = new ArrayList<>();
        List<PsiFile> otherFiles = new ArrayList<>();
        for (Map.Entry<PsiFile, PsiClass[]> entry : fileToClasses.entrySet()) {
            PsiFile psiFile = entry.getKey();
            if (psiFile instanceof PsiClassOwner && entry.getValue() != null) {
                String relativePath = map == null ? null : map.get(psiFile);
                if (relativePath == null || relativePath.isEmpty()) {
                    classFiles.add(psiFile);
                }
            }
            else {
                otherFiles.add(psiFile);
            }
        }
        int[] choice = fileToClasses.size() > 1 ? new int[]{-1} : null;
        return askAboutExistingFiles(classFiles.iterator(), true, map, copyClassName, targetDirectory, choice, skipped, commandGroup)
            .thenCompose(goOn -> goOn
                ? askAboutExistingFiles(otherFiles.iterator(), false, map, copyClassName, targetDirectory, choice, skipped, commandGroup)
                : CompletableFuture.completedFuture(Boolean.FALSE))
            .thenApply(ignored -> skipped);
    }

    /**
     * @return {@code false} when a class file is skipped, which ends the copy
     */
    @RequiredUIAccess
    private static CompletableFuture<Boolean> askAboutExistingFiles(
        Iterator<PsiFile> files,
        boolean classFiles,
        @Nullable Map<PsiFile, String> map,
        String copyClassName,
        PsiDirectory targetDirectory,
        int @Nullable [] choice,
        Set<PsiFile> skipped,
        Object commandGroup
    ) {
        while (files.hasNext()) {
            PsiFile file = files.next();
            PsiDirectory directory = classFiles ? targetDirectory : findRelativeDir(targetDirectory, map == null ? null : map.get(file));
            CompletableFuture<Boolean> skip = CommonRefactoringUtil.checkFileExistAsync(
                directory,
                choice,
                file,
                getNewFileName(file, copyClassName),
                RefactoringLocalize.commandNameCopy(),
                commandGroup
            );
            if (!skip.isDone() || skip.isCompletedExceptionally()) {
                return skip.thenCompose(skipFile -> {
                    if (skipFile) {
                        skipped.add(file);
                        if (classFiles) {
                            return CompletableFuture.completedFuture(Boolean.FALSE);
                        }
                    }
                    return askAboutExistingFiles(files, classFiles, map, copyClassName, targetDirectory, choice, skipped, commandGroup);
                });
            }
            if (skip.join()) {
                skipped.add(file);
                if (classFiles) {
                    return CompletableFuture.completedFuture(Boolean.FALSE);
                }
            }
        }
        return CompletableFuture.completedFuture(Boolean.TRUE);
    }

    /**
     * The existing directory the relative path leads to, or {@code null} when it is still to be created.
     */
    @RequiredReadAction
    private static @Nullable PsiDirectory findRelativeDir(PsiDirectory directory, @Nullable String relativePath) {
        if (relativePath == null || relativePath.isEmpty()) {
            return directory;
        }
        PsiDirectory current = directory;
        for (String pathElement : relativePath.split("/")) {
            current = current.findSubdirectory(pathElement);
            if (current == null) {
                return null;
            }
        }
        return current;
    }

    /**
     * @param skipped the files the user chose not to copy over the ones already in the target
     */
    @Nullable
    @RequiredWriteAction
    private static PsiElement doCopyClasses(
        Map<PsiFile, PsiClass[]> fileToClasses,
        @Nullable Map<PsiFile, String> map,
        String copyClassName,
        PsiDirectory targetDirectory,
        Project project,
        Set<PsiFile> skipped
    ) throws IncorrectOperationException {
        PsiElement newElement = null;
        Map<PsiClass, PsiElement> oldToNewMap = new HashMap<>();
        for (PsiClass[] psiClasses : fileToClasses.values()) {
            if (psiClasses != null) {
                for (PsiClass aClass : psiClasses) {
                    if (aClass instanceof SyntheticElement) {
                        continue;
                    }
                    oldToNewMap.put(aClass, null);
                }
            }
        }
        List<PsiFile> createdFiles = new ArrayList<>(fileToClasses.size());
        List<PsiFile> files = new ArrayList<>();
        for (Map.Entry<PsiFile, PsiClass[]> entry : fileToClasses.entrySet()) {
            PsiFile psiFile = entry.getKey();
            PsiClass[] sources = entry.getValue();
            if (psiFile instanceof PsiClassOwner && sources != null) {
                if (skipped.contains(psiFile)) {
                    return null;
                }
                PsiFile createdFile = copy(psiFile, targetDirectory, copyClassName, map == null ? null : map.get(psiFile));
                for (PsiClass destination : ((PsiClassOwner) createdFile).getClasses()) {
                    if (destination instanceof SyntheticElement) {
                        continue;
                    }
                    PsiClass source = findByName(sources, destination.getName());
                    if (source != null) {
                        PsiClass copy = copy(source, copyClassName);
                        newElement = destination.replace(copy);
                        oldToNewMap.put(source, newElement);
                    }
                    else {
                        destination.delete();
                    }
                }
                createdFiles.add(createdFile);
            }
            else {
                files.add(psiFile);
            }
        }

        for (PsiFile file : files) {
            if (skipped.contains(file)) {
                continue;
            }
            PsiDirectory finalTarget = targetDirectory;
            String relativePath = map != null ? map.get(file) : null;
            if (relativePath != null && !relativePath.isEmpty()) {
                finalTarget = buildRelativeDir(targetDirectory, relativePath).findOrCreateTargetDirectory();
            }
            // what to do with a file already there was asked before the copy: one the user chose to overwrite is gone now,
            // and one still in the way is skipped rather than asked about inside the write action
            PsiFile fileCopy;
            try {
                fileCopy = CopyFilesOrDirectoriesHandler.copyToDirectoryAsync(
                    file,
                    getNewFileName(file, copyClassName),
                    finalTarget,
                    new int[]{1},
                    null
                ).join();
            }
            catch (CompletionException e) {
                Throwable cause = e.getCause();
                if (cause instanceof IncorrectOperationException incorrectOperation) {
                    throw incorrectOperation;
                }
                throw new IncorrectOperationException(cause == null ? e.getMessage() : cause.getMessage());
            }
            if (fileCopy != null) {
                createdFiles.add(fileCopy);
            }
        }

        Set<PsiElement> rebindExpressions = new HashSet<>();
        for (PsiElement element : oldToNewMap.values()) {
            if (element == null) {
                LOG.error(oldToNewMap.keySet());
                continue;
            }
            decodeRefs(element, oldToNewMap, rebindExpressions);
        }

        JavaCodeStyleManager codeStyleManager = JavaCodeStyleManager.getInstance(project);
        for (PsiFile psiFile : createdFiles) {
            if (psiFile instanceof PsiJavaFile javaFile) {
                codeStyleManager.removeRedundantImports(javaFile);
            }
        }
        for (PsiElement expression : rebindExpressions) {
            codeStyleManager.shortenClassReferences(expression);
        }
        new OptimizeImportsProcessor(project, createdFiles.toArray(new PsiFile[createdFiles.size()]), null).run();
        return newElement != null ? newElement : createdFiles.size() > 0 ? createdFiles.get(0) : null;
    }

    @RequiredWriteAction
    private static PsiFile copy(PsiFile file, PsiDirectory directory, String name, @Nullable String relativePath) {
        String fileName = getNewFileName(file, name);
        if (relativePath != null && !relativePath.isEmpty()) {
            return buildRelativeDir(directory, relativePath).findOrCreateTargetDirectory().copyFileFrom(fileName, file);
        }
        return directory.copyFileFrom(fileName, file);
    }

    @RequiredReadAction
    private static String getNewFileName(PsiFile file, String name) {
        if (name != null) {
            if (file instanceof PsiClassOwner classOwner) {
                PsiClass[] classes = classOwner.getClasses();
                if (classes.length > 0 && !(classes[0] instanceof SyntheticElement)) {
                    return name + "." + file.getViewProvider().getVirtualFile().getExtension();
                }
            }
            return name;
        }
        return file.getName();
    }

    private static MoveDirectoryWithClassesProcessor.TargetDirectoryWrapper buildRelativeDir(
        PsiDirectory directory,
        String relativePath
    ) {
        MoveDirectoryWithClassesProcessor.TargetDirectoryWrapper current = null;
        for (String pathElement : relativePath.split("/")) {
            if (current == null) {
                current = new MoveDirectoryWithClassesProcessor.TargetDirectoryWrapper(directory, pathElement);
            }
            else {
                current = new MoveDirectoryWithClassesProcessor.TargetDirectoryWrapper(current, pathElement);
            }
        }
        LOG.assertTrue(current != null);
        return current;
    }

    private static PsiClass copy(PsiClass aClass, String name) {
        PsiClass classNavigationElement = (PsiClass) aClass.getNavigationElement();
        PsiClass classCopy = (PsiClass) classNavigationElement.copy();
        if (name != null) {
            classCopy.setName(name);
        }
        return classCopy;
    }

    @Nullable
    @RequiredReadAction
    private static PsiClass findByName(PsiClass[] classes, String name) {
        if (name != null) {
            for (PsiClass aClass : classes) {
                if (name.equals(aClass.getName())) {
                    return aClass;
                }
            }
        }
        return null;
    }

    @RequiredWriteAction
    private static void rebindExternalReferences(
        PsiElement element,
        Map<PsiClass, PsiElement> oldToNewMap,
        Set<PsiElement> rebindExpressions
    ) {
        LocalSearchScope searchScope = new LocalSearchScope(element);
        for (PsiClass aClass : oldToNewMap.keySet()) {
            PsiElement newClass = oldToNewMap.get(aClass);
            for (PsiReference reference : ReferencesSearch.search(aClass, searchScope)) {
                rebindExpressions.add(reference.bindToElement(newClass));
            }
        }
    }


    @RequiredWriteAction
    private static void decodeRefs(
        PsiElement element,
        final Map<PsiClass, PsiElement> oldToNewMap,
        final Set<PsiElement> rebindExpressions
    ) {
        element.accept(new JavaRecursiveElementVisitor() {
            @Override
            @RequiredWriteAction
            public void visitReferenceExpression(PsiReferenceExpression expression) {
                decodeRef(expression, oldToNewMap, rebindExpressions);
                super.visitReferenceExpression(expression);
            }

            @Override
            @RequiredWriteAction
            public void visitNewExpression(PsiNewExpression expression) {
                PsiJavaCodeReferenceElement referenceElement = expression.getClassReference();
                if (referenceElement != null) {
                    decodeRef(referenceElement, oldToNewMap, rebindExpressions);
                }
                super.visitNewExpression(expression);
            }

            @Override
            @RequiredWriteAction
            public void visitTypeElement(PsiTypeElement type) {
                PsiJavaCodeReferenceElement referenceElement = type.getInnermostComponentReferenceElement();
                if (referenceElement != null) {
                    decodeRef(referenceElement, oldToNewMap, rebindExpressions);
                }
                super.visitTypeElement(type);
            }
        });
        rebindExternalReferences(element, oldToNewMap, rebindExpressions);
    }

    @RequiredWriteAction
    private static void decodeRef(
        PsiJavaCodeReferenceElement expression,
        Map<PsiClass, PsiElement> oldToNewMap,
        Set<PsiElement> rebindExpressions
    ) {
        if (expression.resolve() instanceof PsiClass psiClass && oldToNewMap.containsKey(psiClass)) {
            rebindExpressions.add(expression.bindToElement(oldToNewMap.get(psiClass)));
        }
    }

    @Nullable
    private static PsiClass[] getTopLevelClasses(PsiElement element) {
        while (true) {
            if (element == null || element instanceof PsiFile) {
                break;
            }
            if (element instanceof PsiClass psiClass && element.getParent() != null
                && psiClass.getContainingClass() == null && !(element instanceof PsiAnonymousClass)) {
                break;
            }
            element = element.getParent();
        }
        if (element instanceof PsiCompiledElement) {
            return null;
        }
        if (element instanceof PsiClassOwner classOwner) {
            PsiClass[] classes = classOwner.getClasses();
            if (classes.length > 0) {
                for (PsiClass aClass : classes) {
                    if (aClass instanceof SyntheticElement) {
                        return null;
                    }
                }

                return classes;
            }
        }
        return element instanceof PsiClass psiClass ? new PsiClass[]{psiClass} : null;
    }
}
