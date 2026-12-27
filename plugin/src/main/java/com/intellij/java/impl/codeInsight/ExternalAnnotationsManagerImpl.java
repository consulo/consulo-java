/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package com.intellij.java.impl.codeInsight;

import com.intellij.java.impl.psi.codeStyle.JavaCodeStyle;
import com.intellij.java.language.impl.codeInsight.ReadableExternalAnnotationsManager;
import com.intellij.java.language.projectRoots.roots.AnnotationOrderRootType;
import com.intellij.java.language.psi.PsiJavaFile;
import com.intellij.java.language.psi.PsiModifierListOwner;
import com.intellij.java.language.psi.PsiNameValuePair;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import consulo.application.Result;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorColors;
import consulo.codeEditor.LogicalPosition;
import consulo.codeEditor.ScrollType;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.component.messagebus.MessageBus;
import consulo.component.messagebus.MessageBusConnection;
import consulo.content.bundle.Sdk;
import consulo.content.bundle.SdkModificator;
import consulo.content.library.Library;
import consulo.dataContext.DataManager;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.document.util.TextRange;
import consulo.fileChooser.FileChooserDescriptor;
import consulo.fileChooser.FileChooserDescriptorFactory;
import consulo.fileChooser.FileChooserFactory;
import consulo.fileEditor.FileEditorManager;
import consulo.language.codeStyle.CodeStyle;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.WriteCommandAction;
import consulo.language.editor.highlight.HighlightManager;
import consulo.language.editor.util.LanguageUndoUtil;
import consulo.language.psi.*;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.logging.attachment.AttachmentFactory;
import consulo.module.content.ProjectRootManager;
import consulo.module.content.layer.event.ModuleRootAdapter;
import consulo.module.content.layer.event.ModuleRootEvent;
import consulo.module.content.layer.event.ModuleRootListener;
import consulo.module.content.layer.orderEntry.LibraryOrderEntry;
import consulo.module.content.layer.orderEntry.ModuleExtensionWithSdkOrderEntry;
import consulo.module.content.layer.orderEntry.ModuleOrderEntry;
import consulo.module.content.layer.orderEntry.OrderEntry;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.platform.base.localize.CommonLocalize;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.project.localize.ProjectLocalize;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awt.DialogWrapper;
import consulo.ui.ex.awt.LocalizeAction;
import consulo.ui.ex.awt.OptionsMessageDialog;
import consulo.ui.ex.awt.UIUtil;
import consulo.ui.ex.popup.BaseListPopupStep;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.ex.popup.PopupStep;
import consulo.ui.image.Image;
import consulo.undoRedo.BasicUndoableAction;
import consulo.undoRedo.CommandProcessor;
import consulo.undoRedo.ProjectUndoManager;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.SmartList;
import consulo.util.lang.Comparing;
import consulo.util.lang.StringUtil;
import consulo.util.lang.xml.XmlStringUtil;
import consulo.virtualFileSystem.ReadonlyStatusHandler;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.VirtualFileManager;
import consulo.virtualFileSystem.event.VirtualFileCopyEvent;
import consulo.virtualFileSystem.event.VirtualFileEvent;
import consulo.virtualFileSystem.event.VirtualFileListener;
import consulo.virtualFileSystem.event.VirtualFileMoveEvent;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import consulo.xml.language.XmlFileType;
import consulo.xml.language.psi.XmlDocument;
import consulo.xml.language.psi.XmlElementFactory;
import consulo.xml.language.psi.XmlFile;
import consulo.xml.language.psi.XmlTag;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.io.IOException;
import java.util.*;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * @author anna
 * @since 2007-06-26
 */
@Singleton
@ServiceImpl
public class ExternalAnnotationsManagerImpl extends ReadableExternalAnnotationsManager {
    private static final Logger LOG = Logger.getInstance(ExternalAnnotationsManagerImpl.class);

    private final MessageBus myBus;

    @Inject
    public ExternalAnnotationsManagerImpl(Project project, PsiManager psiManager) {
        super(psiManager);
        myBus = project.getMessageBus();
        MessageBusConnection connection = myBus.connect(project);
        connection.subscribe(ModuleRootListener.class, new ModuleRootAdapter() {
            @Override
            public void rootsChanged(ModuleRootEvent event) {
                dropCache();
            }
        });

        MyVirtualFileListener fileListener = new MyVirtualFileListener();
        VirtualFileManager.getInstance().addVirtualFileListener(fileListener);
        Disposer.register(myPsiManager.getProject(), () -> VirtualFileManager.getInstance().removeVirtualFileListener(fileListener));
    }

    public static boolean areExternalAnnotationsApplicable(PsiModifierListOwner owner) {
        return owner.isPhysical()
            && (!owner.getManager()
            .isInProject(owner) || JavaCodeStyle.of(CodeStyle.getSettings(owner.getProject())).get(JavaCodeStyle.USE_EXTERNAL_ANNOTATIONS));
    }

    @RequiredWriteAction
    private void notifyAfterAnnotationChanging(PsiModifierListOwner owner, String annotationFQName, boolean successful) {
        myBus.syncPublisher(TOPIC).afterExternalAnnotationChanging(owner, annotationFQName, successful);
        myPsiManager.getModificationTracker().incCounter();
    }

    @RequiredWriteAction
    private void notifyChangedExternally() {
        myBus.syncPublisher(TOPIC).externalAnnotationsChangedExternally();
        myPsiManager.getModificationTracker().incCounter();
    }

    @Override
    @RequiredUIAccess
    public void annotateExternally(
        PsiModifierListOwner listOwner,
        String annotationFQName,
        PsiFile fromFile,
        PsiNameValuePair @Nullable [] value
    ) {
        UIAccess.assertIsUIThread();
        Application application = listOwner.getApplication();
        LOG.assertTrue(!application.isWriteAccessAllowed());

        Project project = myPsiManager.getProject();
        PsiFile containingFile = listOwner.getContainingFile();
        if (!(containingFile instanceof PsiJavaFile)) {
            notifyAfterAnnotationChanging(listOwner, annotationFQName, false);
            return;
        }
        String packageName = ((PsiJavaFile) containingFile).getPackageName();
        VirtualFile containingVirtualFile = containingFile.getVirtualFile();
        LOG.assertTrue(containingVirtualFile != null);
        List<OrderEntry> entries = ProjectRootManager.getInstance(project).getFileIndex().getOrderEntriesForFile(containingVirtualFile);
        if (entries.isEmpty()) {
            notifyAfterAnnotationChanging(listOwner, annotationFQName, false);
            return;
        }
        annotateEntriesExternally(entries, 0, project, listOwner, annotationFQName, fromFile, packageName, value);
    }

    /**
     * Annotates in the order entries from the given index - an entry without an annotations root asks for one, and the
     * next entries are processed once it is chosen.
     */
    @RequiredUIAccess
    private void annotateEntriesExternally(
        List<OrderEntry> entries,
        int fromIndex,
        Project project,
        PsiModifierListOwner listOwner,
        String annotationFQName,
        PsiFile fromFile,
        String packageName,
        PsiNameValuePair @Nullable [] value
    ) {
        Application application = listOwner.getApplication();
        for (int i = fromIndex; i < entries.size(); i++) {
            OrderEntry entry = entries.get(i);
            if (entry instanceof ModuleOrderEntry) {
                continue;
            }
            VirtualFile[] roots = AnnotationOrderRootType.getFiles(entry);
            roots = filterByReadOnliness(roots);

            if (roots.length > 0) {
                chooseRootAndAnnotateExternally(listOwner, annotationFQName, fromFile, project, packageName, roots, value);
            }
            else {
                if (application.isUnitTestMode() || application.isHeadlessEnvironment()) {
                    notifyAfterAnnotationChanging(listOwner, annotationFQName, false);
                    return;
                }
                int nextIndex = i + 1;
                DumbService dumbService = DumbService.getInstance(project);
                dumbService.setAlternativeResolveEnabled(true);
                setupRootAndAnnotateExternally(entry, project, listOwner, annotationFQName, fromFile, packageName, value)
                    .whenComplete((annotated, error) -> {
                        dumbService.setAlternativeResolveEnabled(false);
                        if (Boolean.TRUE.equals(annotated)) {
                            annotateEntriesExternally(
                                entries,
                                nextIndex,
                                project,
                                listOwner,
                                annotationFQName,
                                fromFile,
                                packageName,
                                value
                            );
                        }
                    });
                return;
            }
        }
    }

    @Nullable
    protected List<XmlFile> findExternalAnnotationsXmlFiles(PsiModifierListOwner listOwner) {
        List<PsiFile> psiFiles = findExternalAnnotationsFiles(listOwner);
        if (psiFiles == null) {
            return null;
        }
        List<XmlFile> xmlFiles = new ArrayList<>();
        for (PsiFile psiFile : psiFiles) {
            if (psiFile instanceof XmlFile xmlFile) {
                xmlFiles.add(xmlFile);
            }
        }
        return xmlFiles;
    }

    /**
     * Asks for an annotations root of the entry and annotates there - completes on the UI thread, with {@code false}
     * when no root is chosen.
     */
    @RequiredUIAccess
    private CompletableFuture<Boolean> setupRootAndAnnotateExternally(
        OrderEntry entry,
        Project project,
        PsiModifierListOwner listOwner,
        String annotationFQName,
        PsiFile fromFile,
        String packageName,
        @Nullable PsiNameValuePair[] value
    ) {
        FileChooserDescriptor descriptor = FileChooserDescriptorFactory.createSingleFolderDescriptor();
        descriptor.withTitle(ProjectLocalize.externalAnnotationsRootChooserTitle(entry.getPresentableName()));
        descriptor.withDescription(ProjectLocalize.externalAnnotationsRootChooserDescription());
        UIAccess uiAccess = UIAccess.current();
        return FileChooserFactory.getInstance()
            .newBuilder(descriptor)
            .project(project)
            .showSingleAsVirtualFile()
            .handleAsync((newRoot, error) -> {
                if (newRoot == null) {
                    notifyAfterAnnotationChanging(listOwner, annotationFQName, false);
                    return false;
                }
                annotateInChosenRoot(entry, project, listOwner, annotationFQName, fromFile, packageName, value, newRoot);
                return true;
            }, uiAccess);
    }

    @RequiredUIAccess
    private void annotateInChosenRoot(
        OrderEntry entry,
        Project project,
        PsiModifierListOwner listOwner,
        String annotationFQName,
        PsiFile fromFile,
        String packageName,
        PsiNameValuePair @Nullable [] value,
        VirtualFile newRoot
    ) {
        new WriteCommandAction(project) {
            @Override
            @RequiredWriteAction
            protected void run(Result result) throws Throwable {
                appendChosenAnnotationsRoot(entry, newRoot);
                XmlFile xmlFileInRoot = findXmlFileInRoot(findExternalAnnotationsXmlFiles(listOwner), newRoot);
                if (xmlFileInRoot != null) { //file already exists under appeared content root
                    if (!FileModificationService.getInstance().preparePsiElementForWrite(xmlFileInRoot)) {
                        notifyAfterAnnotationChanging(listOwner, annotationFQName, false);
                        return;
                    }
                    annotateExternally(listOwner, annotationFQName, xmlFileInRoot, fromFile, value);
                }
                else {
                    XmlFile annotationsXml = createAnnotationsXml(newRoot, packageName);
                    if (annotationsXml != null) {
                        List<PsiFile> createdFiles = new SmartList<>(annotationsXml);
                        cacheExternalAnnotations(packageName, fromFile, createdFiles);
                    }
                    annotateExternally(listOwner, annotationFQName, annotationsXml, fromFile, value);
                }
            }
        }.execute();
    }

    @Nullable
    private static XmlFile findXmlFileInRoot(@Nullable List<XmlFile> xmlFiles, VirtualFile root) {
        if (xmlFiles != null) {
            for (XmlFile xmlFile : xmlFiles) {
                VirtualFile vf = xmlFile.getVirtualFile();
                if (vf != null) {
                    if (VirtualFileUtil.isAncestor(root, vf, false)) {
                        return xmlFile;
                    }
                }
            }
        }
        return null;
    }

    @RequiredWriteAction
    private void chooseRootAndAnnotateExternally(
        final PsiModifierListOwner listOwner,
        final String annotationFQName,
        final PsiFile fromFile,
        final Project project,
        final String packageName,
        VirtualFile[] roots,
        final PsiNameValuePair @Nullable [] value
    ) {
        if (roots.length > 1) {
            JBPopupFactory.getInstance().createListPopup(new BaseListPopupStep<VirtualFile>("Annotation Roots", roots) {
                @Override
                @RequiredWriteAction
                public void canceled() {
                    notifyAfterAnnotationChanging(listOwner, annotationFQName, false);
                }

                @Override
                @RequiredWriteAction
                public PopupStep onChosen(VirtualFile file, boolean finalChoice) {
                    annotateExternally(file, listOwner, project, packageName, annotationFQName, fromFile, value);
                    return FINAL_CHOICE;
                }

                @Override
                public String getTextFor(VirtualFile value) {
                    return value.getPresentableUrl();
                }

                @Override
                public Image getIconFor(VirtualFile aValue) {
                    return PlatformIconGroup.modulesAnnotation();
                }
            }).showInBestPositionFor(DataManager.getInstance().getDataContext());
        }
        else {
            annotateExternally(roots[0], listOwner, project, packageName, annotationFQName, fromFile, value);
        }
    }

    private static VirtualFile[] filterByReadOnliness(VirtualFile[] files) {
        List<VirtualFile> result = ContainerUtil.filter(files, VirtualFile::isInLocalFileSystem);
        return VirtualFileUtil.toVirtualFileArray(result);
    }

    @RequiredWriteAction
    private void annotateExternally(
        final VirtualFile root,
        final PsiModifierListOwner listOwner,
        final Project project,
        final String packageName,
        final String annotationFQName,
        final PsiFile fromFile,
        final PsiNameValuePair @Nullable [] value
    ) {
        List<XmlFile> xmlFiles = findExternalAnnotationsXmlFiles(listOwner);

        final XmlFile existingXml = findXmlFileInRoot(xmlFiles, root);
        if (existingXml != null && !FileModificationService.getInstance().preparePsiElementForWrite(existingXml)) {
            notifyAfterAnnotationChanging(listOwner, annotationFQName, false);
            return;
        }

        final Set<PsiFile> annotationFiles = xmlFiles == null ? new HashSet<>() : new HashSet<>(xmlFiles);

        new WriteCommandAction(project) {
            @Override
            @RequiredWriteAction
            protected void run(Result result) throws Throwable {
                if (existingXml != null) {
                    annotateExternally(listOwner, annotationFQName, existingXml, fromFile, value);
                }
                else {
                    XmlFile newXml = createAnnotationsXml(root, packageName);
                    if (newXml == null) {
                        notifyAfterAnnotationChanging(listOwner, annotationFQName, false);
                    }
                    else {
                        annotationFiles.add(newXml);
                        cacheExternalAnnotations(packageName, fromFile, new SmartList<>(annotationFiles));
                        annotateExternally(listOwner, annotationFQName, newXml, fromFile, value);
                    }
                }

                ProjectUndoManager.getInstance(project).undoableActionPerformed(new BasicUndoableAction() {
                    @Override
                    @RequiredWriteAction
                    public void undo() {
                        dropCache();
                        notifyChangedExternally();
                    }

                    @Override
                    @RequiredWriteAction
                    public void redo() {
                        dropCache();
                        notifyChangedExternally();
                    }
                });
            }
        }.execute();
    }

    @Override
    @RequiredUIAccess
    public boolean deannotate(PsiModifierListOwner listOwner, String annotationFQN) {
        UIAccess.assertIsUIThread();
        return processExistingExternalAnnotations(listOwner, annotationFQN, annotationTag ->
        {
            PsiElement parent = annotationTag.getParent();
            annotationTag.delete();
            if (parent instanceof XmlTag xmlTag) {
                if (xmlTag.getSubTags().length == 0) {
                    parent.delete();
                }
            }
            return true;
        });
    }

    @Override
    @RequiredUIAccess
    public boolean editExternalAnnotation(
        PsiModifierListOwner listOwner,
        String annotationFQN,
        PsiNameValuePair @Nullable [] value
    ) {
        UIAccess.assertIsUIThread();
        return processExistingExternalAnnotations(listOwner, annotationFQN, annotationTag -> {
            annotationTag.replace(
                XmlElementFactory.getInstance(myPsiManager.getProject()).createTagFromText(createAnnotationTag(annotationFQN, value))
            );
            return true;
        });
    }

    @RequiredWriteAction
    private boolean processExistingExternalAnnotations(
        PsiModifierListOwner listOwner,
        String annotationFQN,
        Predicate<XmlTag> annotationTagProcessor
    ) {
        try {
            List<XmlFile> files = findExternalAnnotationsXmlFiles(listOwner);
            if (files == null) {
                notifyAfterAnnotationChanging(listOwner, annotationFQN, false);
                return false;
            }
            boolean processedAnything = false;
            for (XmlFile file : files) {
                if (!file.isValid()) {
                    continue;
                }
                if (ReadonlyStatusHandler.getInstance(myPsiManager.getProject())
                    .ensureFilesWritable(file.getVirtualFile())
                    .hasReadonlyFiles()) {
                    continue;
                }
                XmlDocument document = file.getDocument();
                if (document == null) {
                    continue;
                }
                XmlTag rootTag = document.getRootTag();
                if (rootTag == null) {
                    continue;
                }
                String externalName = getExternalName(listOwner, false);

                List<XmlTag> tagsToProcess = new ArrayList<>();
                for (XmlTag tag : rootTag.getSubTags()) {
                    String className = StringUtil.unescapeXml(tag.getAttributeValue("name"));
                    if (!Comparing.strEqual(className, externalName)) {
                        continue;
                    }
                    for (XmlTag annotationTag : tag.getSubTags()) {
                        if (!Comparing.strEqual(annotationTag.getAttributeValue("name"), annotationFQN)) {
                            continue;
                        }
                        tagsToProcess.add(annotationTag);
                        processedAnything = true;
                    }
                }
                if (tagsToProcess.isEmpty()) {
                    continue;
                }

                CommandProcessor.getInstance().executeCommand(myPsiManager.getProject(), () ->
                {
                    PsiDocumentManager.getInstance(myPsiManager.getProject()).commitAllDocuments();
                    try {
                        for (XmlTag annotationTag : tagsToProcess) {
                            annotationTagProcessor.test(annotationTag);
                        }
                        commitChanges(file);
                    }
                    catch (IncorrectOperationException e) {
                        LOG.error(e);
                    }
                }, ExternalAnnotationsManagerImpl.class.getName(), null);
            }
            notifyAfterAnnotationChanging(listOwner, annotationFQN, processedAnything);
            return processedAnything;
        }
        finally {
            dropCache();
        }
    }

    @Override
    @RequiredUIAccess
    public AnnotationPlace chooseAnnotationsPlace(PsiElement element) {
        UIAccess.assertIsUIThread();
        return chooseAnnotationsPlace(element, () -> confirmNewExternalAnnotationRoot(element));
    }

    @RequiredUIAccess
    private static AnnotationPlace confirmNewExternalAnnotationRoot(PsiElement element) {
        PsiFile containingFile = element.getContainingFile();
        Project project = containingFile.getProject();
        Application application = project.getApplication();
        MyExternalPromptDialog dialog = application.isUnitTestMode() || application.isHeadlessEnvironment()
            ? null
            : new MyExternalPromptDialog(project);
        if (dialog != null && dialog.isToBeShown()) {
            PsiElement highlightElement = element instanceof PsiNameIdentifierOwner nameIdentifierOwner
                ? nameIdentifierOwner.getNameIdentifier()
                : element.getNavigationElement();
            LOG.assertTrue(highlightElement != null);
            Editor editor = FileEditorManager.getInstance(project).getSelectedTextEditor();
            List<RangeHighlighter> highlighters = new ArrayList<>();
            boolean highlight =
                editor != null && editor.getDocument() == PsiDocumentManager.getInstance(project).getDocument(containingFile);
            try {
                if (highlight) {
                    //do not highlight for batch inspections
                    TextRange textRange = highlightElement.getTextRange();
                    HighlightManager.getInstance(project).addRangeHighlight(editor,
                        textRange.getStartOffset(), textRange.getEndOffset(),
                        EditorColors.SEARCH_RESULT_ATTRIBUTES, true, highlighters
                    );
                    LogicalPosition logicalPosition = editor.offsetToLogicalPosition(textRange.getStartOffset());
                    editor.getScrollingModel().scrollTo(logicalPosition, ScrollType.CENTER);
                }

                dialog.show();
                if (dialog.getExitCode() == 2) {
                    return AnnotationPlace.EXTERNAL;
                }
                else if (dialog.getExitCode() == 1) {
                    return AnnotationPlace.NOWHERE;
                }
            }
            finally {
                if (highlight) {
                    HighlightManager.getInstance(project).removeSegmentHighlighter(editor, highlighters.get(0));
                }
            }
        }
        else if (dialog != null) {
            dialog.close(DialogWrapper.OK_EXIT_CODE);
        }
        return AnnotationPlace.IN_CODE;
    }

    private AnnotationPlace chooseAnnotationsPlace(
        PsiElement element,
        Supplier<? extends AnnotationPlace> confirmNewExternalAnnotationRoot
    ) {
        if (!element.isPhysical() && !(element.getOriginalElement() instanceof PsiCompiledElement)) {
            return AnnotationPlace.IN_CODE; //element just created
        }
        if (!element.getManager().isInProject(element)) {
            return AnnotationPlace.EXTERNAL;
        }
        Project project = myPsiManager.getProject();

        //choose external place iff USE_EXTERNAL_ANNOTATIONS option is on,
        //otherwise external annotations should be read-only
        PsiFile containingFile = element.getContainingFile();
        if (containingFile != null && JavaCodeStyle.of(containingFile).get(JavaCodeStyle.USE_EXTERNAL_ANNOTATIONS)) {
            VirtualFile virtualFile = containingFile.getVirtualFile();
            LOG.assertTrue(virtualFile != null);
            List<OrderEntry> entries = ProjectRootManager.getInstance(project).getFileIndex().getOrderEntriesForFile(virtualFile);
            if (!entries.isEmpty()) {
                for (OrderEntry entry : entries) {
                    if (!(entry instanceof ModuleOrderEntry)) {
                        if (AnnotationOrderRootType.getUrls(entry).length > 0) {
                            return AnnotationPlace.EXTERNAL;
                        }
                        break;
                    }
                }
            }

            return confirmNewExternalAnnotationRoot.get();
        }
        return AnnotationPlace.IN_CODE;
    }

    @Override
    public AnnotationPlace chooseAnnotationsPlaceNoUi(PsiElement element) {
        return chooseAnnotationsPlace(element, () -> AnnotationPlace.NEED_ASK_USER);
    }

    private void appendChosenAnnotationsRoot(OrderEntry entry, VirtualFile vFile) {
        if (entry instanceof LibraryOrderEntry libraryOrderEntry) {
            Library library = libraryOrderEntry.getLibrary();
            LOG.assertTrue(library != null);
            Library.ModifiableModel model = library.getModifiableModel();
            model.addRoot(vFile, AnnotationOrderRootType.ID);
            model.commit();
        }
        else if (entry instanceof ModuleExtensionWithSdkOrderEntry moduleExtensionWithSdkOrderEntry) {
            Sdk sdk = moduleExtensionWithSdkOrderEntry.getSdk();
            LOG.assertTrue(sdk != null);
            SdkModificator sdkModificator = sdk.getSdkModificator();
            sdkModificator.addRoot(vFile, AnnotationOrderRootType.ID);
            sdkModificator.commitChanges();
        }
        dropCache();
    }

    @RequiredWriteAction
    private void annotateExternally(
        PsiModifierListOwner listOwner,
        String annotationFQName,
        @Nullable XmlFile xmlFile,
        PsiFile codeUsageFile,
        PsiNameValuePair @Nullable [] values
    ) {
        if (xmlFile == null) {
            notifyAfterAnnotationChanging(listOwner, annotationFQName, false);
            return;
        }
        try {
            XmlDocument document = xmlFile.getDocument();
            if (document != null) {
                XmlTag rootTag = document.getRootTag();
                String externalName = getExternalName(listOwner, false);
                if (externalName == null) {
                    LOG.info("member without external name: " + listOwner);
                }
                if (rootTag != null && externalName != null) {
                    XmlTag anchor = null;
                    for (XmlTag item : rootTag.getSubTags()) {
                        int compare = Comparing.compare(externalName, StringUtil.unescapeXml(item.getAttributeValue("name")));
                        if (compare == 0) {
                            anchor = null;
                            for (XmlTag annotation : item.getSubTags()) {
                                compare = Comparing.compare(annotationFQName, annotation.getAttributeValue("name"));
                                if (compare == 0) {
                                    annotation.delete();
                                    break;
                                }
                                anchor = annotation;
                            }
                            XmlTag newTag = XmlElementFactory.getInstance(myPsiManager.getProject())
                                .createTagFromText(createAnnotationTag(annotationFQName, values));
                            item.addAfter(newTag, anchor);
                            commitChanges(xmlFile);
                            notifyAfterAnnotationChanging(listOwner, annotationFQName, true);
                            return;
                        }
                        if (compare < 0) {
                            break;
                        }
                        anchor = item;
                    }
                    String text = "<item name=\'" + XmlStringUtil.escapeAttr(externalName, '\'') + "\'>\n";
                    text += createAnnotationTag(annotationFQName, values);
                    text += "</item>";
                    rootTag.addAfter(XmlElementFactory.getInstance(myPsiManager.getProject()).createTagFromText(text), anchor);
                    commitChanges(xmlFile);
                    notifyAfterAnnotationChanging(listOwner, annotationFQName, true);
                    return;
                }
            }
            notifyAfterAnnotationChanging(listOwner, annotationFQName, false);
        }
        catch (IncorrectOperationException e) {
            LOG.error(e);
            notifyAfterAnnotationChanging(listOwner, annotationFQName, false);
        }
        finally {
            dropCache();
            if (codeUsageFile.getVirtualFile().isInLocalFileSystem()) {
                LanguageUndoUtil.markPsiFileForUndo(codeUsageFile);
            }
        }
    }

    @RequiredWriteAction
    private static void sortItems(XmlFile xmlFile) {
        XmlDocument document = xmlFile.getDocument();
        if (document == null) {
            return;
        }
        XmlTag rootTag = document.getRootTag();
        if (rootTag == null) {
            return;
        }

        List<XmlTag> itemTags = new ArrayList<>();
        for (XmlTag item : rootTag.getSubTags()) {
            if (item.getAttributeValue("name") != null) {
                itemTags.add(item);
            }
            else {
                item.delete();
            }
        }

        List<XmlTag> sorted = new ArrayList<>(itemTags);
        Collections.sort(
            sorted,
            (item1, item2) -> {
                String externalName1 = item1.getAttributeValue("name");
                String externalName2 = item2.getAttributeValue("name");
                assert externalName1 != null && externalName2 != null; // null names were not added
                return externalName1.compareTo(externalName2);
            }
        );
        if (!sorted.equals(itemTags)) {
            for (XmlTag item : sorted) {
                rootTag.addAfter(item, null);
                item.delete();
            }
        }
    }

    @RequiredWriteAction
    private void commitChanges(XmlFile xmlFile) {
        sortItems(xmlFile);
        PsiDocumentManager documentManager = PsiDocumentManager.getInstance(myPsiManager.getProject());
        Document doc = documentManager.getDocument(xmlFile);
        assert doc != null;
        documentManager.doPostponedOperationsAndUnblockDocument(doc);
        FileDocumentManager.getInstance().saveDocument(doc);
    }

    @RequiredReadAction
    private static String createAnnotationTag(String annotationFQName, PsiNameValuePair @Nullable [] values) {
        String text;
        if (values != null && values.length != 0) {
            text = "  <annotation name=\'" + annotationFQName + "\'>\n" + StringUtil.join(
                values,
                pair -> "<val" + (pair.getName() != null ? " name=\"" + pair.getName() + "\"" : "") +
                    " val=\"" + XmlStringUtil.escapeAttr(pair.getValue().getText(), '"') + "\"/>",
                "    \n"
            ) + "  </annotation>";
        }
        else {
            text = "  <annotation name=\'" + annotationFQName + "\'/>\n";
        }
        return text;
    }

    @Nullable
    @RequiredWriteAction
    private XmlFile createAnnotationsXml(VirtualFile root, String packageName) {
        String[] dirs = packageName.split("[\\.]");
        for (String dir : dirs) {
            if (dir.isEmpty()) {
                break;
            }
            VirtualFile subdir = root.findChild(dir);
            if (subdir == null) {
                try {
                    subdir = root.createChildDirectory(null, dir);
                }
                catch (IOException e) {
                    LOG.error(e);
                }
            }
            root = subdir;
        }
        PsiDirectory directory = myPsiManager.findDirectory(root);
        if (directory == null) {
            return null;
        }

        PsiFile psiFile = directory.findFile(ANNOTATIONS_XML);
        if (psiFile instanceof XmlFile xmlFile) {
            return xmlFile;
        }

        try {
            PsiFileFactory factory = PsiFileFactory.getInstance(myPsiManager.getProject());
            return (XmlFile) directory.add(factory.createFileFromText(ANNOTATIONS_XML, XmlFileType.INSTANCE, "<root></root>"));
        }
        catch (IncorrectOperationException e) {
            LOG.error(e);
        }
        return null;
    }

    @Override
    @RequiredReadAction
    protected void duplicateError(PsiFile file, String externalName, String text) {
        String message = text + "; for signature: '" + externalName + "' in the file " + file.getVirtualFile().getPresentableUrl();
        LOG.error(message, AttachmentFactory.get().create("file.txt", file.getText()));
    }

    private static class MyExternalPromptDialog extends OptionsMessageDialog {
        private final Project myProject;

        public MyExternalPromptDialog(Project project) {
            super(
                project,
                ProjectLocalize.externalAnnotationsSuggestionMessage(),
                ProjectLocalize.externalAnnotationPrompt(),
                UIUtil.getQuestionIcon()
            );
            myProject = project;
            init();
        }

        @Override
        protected LocalizeValue getOkActionValue() {
            return ProjectLocalize.externalAnnotationsInCodeOption();
        }

        @Override
        protected LocalizeValue getCancelActionValue() {
            return CommonLocalize.buttonCancel();
        }

        @Override
        protected LocalizeAction[] createActions() {
            LocalizeAction okAction = getOKAction();
            return new LocalizeAction[]{
                okAction,
                new LocalizeAction(ProjectLocalize.externalAnnotationsExternalOption()) {
                    @Override
                    public void actionPerformed(ActionEvent e) {
                        if (canBeHidden()) {
                            setToBeShown(toBeShown(), true);
                        }
                        close(2);
                    }
                },
                getCancelAction()
            };
        }

        @Override
        protected boolean isToBeShown() {
            return JavaCodeStyle.of(CodeStyle.getSettings(myProject)).get(JavaCodeStyle.USE_EXTERNAL_ANNOTATIONS);
        }

        @Override
        protected void setToBeShown(boolean value, boolean onOk) {
            JavaCodeStyle.of(CodeStyle.getSettings(myProject)).set(JavaCodeStyle.USE_EXTERNAL_ANNOTATIONS, value);
        }

        @Override
        protected JComponent createNorthPanel() {
            JPanel northPanel = (JPanel) super.createNorthPanel();
            northPanel.add(new JLabel(ProjectLocalize.externalAnnotationsSuggestionMessage().get()), BorderLayout.CENTER);
            return northPanel;
        }

        @Override
        protected boolean shouldSaveOptionsOnCancel() {
            return true;
        }
    }

    private class MyVirtualFileListener implements VirtualFileListener {
        @RequiredWriteAction
        private void processEvent(VirtualFileEvent event) {
            if (event.isFromRefresh() && ANNOTATIONS_XML.equals(event.getFileName())) {
                dropCache();
                notifyChangedExternally();
            }
        }

        @Override
        @RequiredWriteAction
        public void contentsChanged(VirtualFileEvent event) {
            processEvent(event);
        }

        @Override
        @RequiredWriteAction
        public void fileCreated(VirtualFileEvent event) {
            processEvent(event);
        }

        @Override
        @RequiredWriteAction
        public void fileDeleted(VirtualFileEvent event) {
            processEvent(event);
        }

        @Override
        @RequiredWriteAction
        public void fileMoved(VirtualFileMoveEvent event) {
            processEvent(event);
        }

        @Override
        @RequiredWriteAction
        public void fileCopied(VirtualFileCopyEvent event) {
            processEvent(event);
        }
    }
}
