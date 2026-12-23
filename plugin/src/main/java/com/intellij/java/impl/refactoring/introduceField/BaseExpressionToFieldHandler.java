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
package com.intellij.java.impl.refactoring.introduceField;

import com.intellij.java.impl.codeInsight.PackageUtil;
import com.intellij.java.impl.refactoring.IntroduceHandlerBase;
import com.intellij.java.impl.refactoring.introduceVariable.IntroduceVariableBase;
import com.intellij.java.impl.refactoring.rename.RenameJavaVariableProcessor;
import com.intellij.java.impl.refactoring.util.EnumConstantsUtil;
import com.intellij.java.impl.refactoring.util.RefactoringUtil;
import com.intellij.java.impl.refactoring.util.occurrences.OccurrenceManager;
import com.intellij.java.language.codeInsight.AnnotationUtil;
import com.intellij.java.language.codeInsight.TestFrameworks;
import com.intellij.java.language.impl.codeInsight.ChangeContextUtil;
import com.intellij.java.language.impl.codeInsight.PsiClassListCellRenderer;
import com.intellij.java.language.impl.refactoring.util.RefactoringChangeUtil;
import com.intellij.java.language.psi.PsiElementFactory;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.java.language.psi.util.PsiUtil;
import com.intellij.java.language.util.VisibilityUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.application.Result;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorColors;
import consulo.codeEditor.EditorPopupHelper;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.ide.util.DirectoryChooserUtil;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.editor.WriteCommandAction;
import consulo.language.editor.completion.lookup.LookupManager;
import consulo.language.editor.highlight.HighlightManager;
import consulo.language.editor.refactoring.introduce.inplace.AbstractInplaceIntroducer;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.util.CommonRefactoringUtil;
import consulo.language.editor.ui.PopupNavigationUtil;
import consulo.language.editor.util.PsiUtilBase;
import consulo.language.impl.psi.CodeEditUtil;
import consulo.language.psi.*;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.popup.JBPopup;
import consulo.util.lang.Comparing;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * @author dsl
 * @since 2002-05-29
 */
public abstract class BaseExpressionToFieldHandler extends IntroduceHandlerBase {
    protected static final Logger LOG = Logger.getInstance(BaseExpressionToFieldHandler.class);

    public enum InitializationPlace {
        IN_CURRENT_METHOD,
        IN_FIELD_DECLARATION,
        IN_CONSTRUCTOR,
        IN_SETUP_METHOD
    }

    private final boolean myIsConstant;
    private PsiClass myParentClass;

    protected BaseExpressionToFieldHandler(boolean isConstant) {
        myIsConstant = isConstant;
    }

    @Override
    @RequiredUIAccess
    protected boolean invokeImpl(Project project, PsiExpression selectedExpr, Editor editor) {
        PsiElement element = getPhysicalElement(selectedExpr);

        PsiFile file = element.getContainingFile();
        LOG.assertTrue(file != null, "expr.getContainingFile() == null");

        if (LOG.isDebugEnabled()) {
            LOG.debug("expression:" + selectedExpr);
        }

        PsiType tempType = getTypeByExpression(selectedExpr);
        if (tempType == null || LambdaUtil.notInferredType(tempType)) {
            LocalizeValue message = RefactoringLocalize.cannotPerformRefactoringWithReason(RefactoringLocalize.unknownExpressionType());
            CommonRefactoringUtil.showErrorHint(project, editor, message, getRefactoringName(), getHelpID());
            return false;
        }

        if (PsiType.VOID.equals(tempType)) {
            LocalizeValue message =
                RefactoringLocalize.cannotPerformRefactoringWithReason(RefactoringLocalize.selectedExpressionHasVoidType());
            CommonRefactoringUtil.showErrorHint(project, editor, message, getRefactoringName(), getHelpID());
            return false;
        }

        myParentClass = getParentClass(selectedExpr);
        List<PsiClass> classes = new ArrayList<>();
        PsiClass aClass = myParentClass;
        while (aClass != null) {
            classes.add(aClass);
            PsiField psiField = ConvertToFieldRunnable.checkForwardRefs(selectedExpr, aClass);
            if (psiField != null && psiField.getParent() == aClass) {
                break;
            }
            aClass = PsiTreeUtil.getParentOfType(aClass, PsiClass.class, true);
        }
        AbstractInplaceIntroducer activeIntroducer = AbstractInplaceIntroducer.getActiveIntroducer(editor);
        boolean shouldSuggestDialog = activeIntroducer instanceof InplaceIntroduceConstantPopup
            && activeIntroducer.startsOnTheSameElement(selectedExpr, null);
        if (classes.size() == 1 || editor == null || project.getApplication().isUnitTestMode() || shouldSuggestDialog) {
            return !convertExpressionToField(selectedExpr, editor, file, project, tempType);
        }
        else {
            PsiClass selection = null;
            for (PsiClass psiClass : classes) {
                if (!(psiClass instanceof PsiAnonymousClass)) {
                    selection = psiClass;
                    break;
                }
            }
            JBPopup popup = PopupNavigationUtil.getPsiElementPopup(
                classes.toArray(new PsiClass[classes.size()]),
                new PsiClassListCellRenderer(),
                "Choose class to introduce " + (myIsConstant ? "constant" : "field"),
                thisClass -> {
                    myParentClass = thisClass;
                    convertExpressionToField(selectedExpr, editor, file, project, tempType);
                    return false;
                },
                selection
            );
            EditorPopupHelper.getInstance().showPopupInBestPositionFor(editor, popup);
        }
        return true;
    }

    @RequiredUIAccess
    private boolean convertExpressionToField(
        PsiExpression selectedExpr,
        @Nullable Editor editor,
        PsiFile file,
        Project project,
        PsiType tempType
    ) {
        /*
        if (myParentClass == null) {
            if (JspPsiUtil.isInJspFile(file)) {
                CommonRefactoringUtil.showErrorHint(
                    project,
                    editor,
                    RefactoringBundle.message("error.not.supported.for.jsp", getRefactoringName()),
                    getRefactoringName(),
                    getHelpID()
                );
                return true;
            }
            else {
                LOG.assertTrue(false);
                return true;
            }
        }
        */

        if (!validClass(myParentClass, editor)) {
            return true;
        }

        if (!CommonRefactoringUtil.checkReadOnlyStatus(project, file)) {
            return true;
        }

        OccurrenceManager occurrenceManager = createOccurrenceManager(selectedExpr, myParentClass);
        PsiExpression[] occurrences = occurrenceManager.getOccurrences();
        PsiElement anchorStatementIfAll = occurrenceManager.getAnchorStatementForAll();

        List<RangeHighlighter> highlighters = null;
        if (editor != null) {
            highlighters = RefactoringUtil.highlightAllOccurrences(project, occurrences, editor);
        }

        PsiElement tempAnchorElement = RefactoringUtil.getParentExpressionAnchorElement(selectedExpr);
        if (!IntroduceConstantHandlerImpl.REFACTORING_NAME.equals(getRefactoringName())
            && IntroduceVariableBase.checkAnchorBeforeThisOrSuper(project, editor, tempAnchorElement, getRefactoringName(), getHelpID())) {
            return true;
        }

        List<RangeHighlighter> occurrenceHighlighters = highlighters;
        PsiClass parentClass = myParentClass;
        UIAccess uiAccess = UIAccess.current();
        showRefactoringDialogAsync(
            project,
            editor,
            parentClass,
            selectedExpr,
            tempType,
            occurrences,
            tempAnchorElement,
            anchorStatementIfAll
        ).whenCompleteAsync((settings, error) -> {
            if (error != null) {
                LOG.error(error);
                return;
            }
            if (settings == null) {
                return;
            }

            PsiType type = settings.getForcedType() != null ? settings.getForcedType() : tempType;

            if (editor != null && occurrenceHighlighters != null) {
                HighlightManager highlightManager = HighlightManager.getInstance(project);
                for (RangeHighlighter highlighter : occurrenceHighlighters) {
                    highlightManager.removeSegmentHighlighter(editor, highlighter);
                }
            }

            Runnable runnable = new ConvertToFieldRunnable(
                settings.getSelectedExpr(),
                settings,
                type,
                settings.getOccurrences(),
                occurrenceManager,
                anchorStatementIfAll,
                tempAnchorElement,
                editor,
                parentClass
            );

            new WriteCommandAction(project, getRefactoringName().get()) {
                @Override
                protected void run(Result result) throws Throwable {
                    runnable.run();
                }
            }.execute();

            // the refactoring went through its dialog: the selection goes, unless a template is running in the editor
            if (editor != null && !editor.isDisposed() && LookupManager.getActiveLookup(editor) == null) {
                editor.getSelectionModel().removeSelection();
            }
        }, uiAccess);
        // the rest waits for the user, in a dialog or in the editor: the selection is left to that
        return true;
    }

    @RequiredWriteAction
    public static void setModifiers(PsiField field, Settings settings) {
        if (!settings.isIntroduceEnumConstant()) {
            if (settings.isDeclareStatic()) {
                PsiUtil.setModifierProperty(field, PsiModifier.STATIC, true);
            }
            if (settings.isDeclareFinal()) {
                PsiUtil.setModifierProperty(field, PsiModifier.FINAL, true);
            }
            if (settings.isAnnotateAsNonNls()) {
                PsiAnnotation annotation = JavaPsiFacade.getInstance(field.getProject()).getElementFactory()
                    .createAnnotationFromText("@" + AnnotationUtil.NON_NLS, field);
                PsiModifierList modifierList = field.getModifierList();
                LOG.assertTrue(modifierList != null);
                modifierList.addAfter(annotation, null);
            }
        }
        JavaCodeStyleManager.getInstance(field.getProject()).shortenClassReferences(field);
    }

    public static PsiElement getPhysicalElement(PsiExpression selectedExpr) {
        PsiElement element = selectedExpr.getUserData(ElementToWorkOn.PARENT);
        if (element == null) {
            element = selectedExpr;
        }
        return element;
    }

    protected abstract OccurrenceManager createOccurrenceManager(PsiExpression selectedExpr, PsiClass parentClass);

    protected final PsiClass getParentClass() {
        return myParentClass;
    }

    protected abstract boolean validClass(PsiClass parentClass, Editor editor);

    @RequiredReadAction
    private static PsiElement getNormalizedAnchor(PsiElement anchorElement) {
        PsiElement child = anchorElement;
        while (child != null) {
            PsiElement prev = child.getPrevSibling();
            if (RefactoringUtil.isExpressionAnchorElement(prev)) {
                break;
            }
            if (prev instanceof PsiJavaToken token && token.getTokenType() == JavaTokenType.LBRACE) {
                break;
            }
            child = prev;
        }

        child = PsiTreeUtil.skipSiblingsForward(child, PsiWhiteSpace.class, PsiComment.class);
        PsiElement anchor;
        if (child != null) {
            anchor = child;
        }
        else {
            anchor = anchorElement;
        }
        return anchor;
    }

    protected abstract String getHelpID();

    /**
     * @return the settings to introduce with, {@code null} to cancel
     */
    @RequiredUIAccess
    protected abstract CompletableFuture<@Nullable Settings> showRefactoringDialogAsync(
        Project project, Editor editor, PsiClass parentClass, PsiExpression expr,
        PsiType type, PsiExpression[] occurrences, PsiElement anchorElement,
        PsiElement anchorElementIfAll
    );


    private static PsiType getTypeByExpression(PsiExpression expr) {
        return RefactoringUtil.getTypeByExpressionWithExpectedType(expr);
    }

    public PsiClass getParentClass(PsiExpression initializerExpression) {
        PsiElement element = initializerExpression.getUserData(ElementToWorkOn.PARENT);
        if (element == null) {
            element = initializerExpression.getParent();
        }
        PsiElement parent = element;
        while (parent != null) {
            if (parent instanceof PsiClass psiClass && !(parent instanceof PsiAnonymousClass && myIsConstant)) {
                return psiClass;
            }
            parent = parent.getParent();
        }
        return null;
    }

    public static PsiMethod getEnclosingConstructor(PsiClass parentClass, PsiElement element) {
        if (element == null) {
            return null;
        }
        PsiMethod[] constructors = parentClass.getConstructors();
        for (PsiMethod constructor : constructors) {
            if (PsiTreeUtil.isAncestor(constructor, element, false)) {
                if (PsiTreeUtil.getParentOfType(element, PsiClass.class) != parentClass) {
                    return null;
                }
                return constructor;
            }
        }
        return null;
    }

    @RequiredWriteAction
    private static void addInitializationToSetUp(
        PsiExpression initializer,
        PsiField field,
        PsiExpression[] occurrences,
        boolean replaceAll,
        PsiClass parentClass
    ) throws IncorrectOperationException {
        PsiMethod setupMethod = TestFrameworks.getInstance().findOrCreateSetUpMethod(parentClass);

        assert setupMethod != null;

        PsiElement anchor = null;
        if (PsiTreeUtil.isAncestor(setupMethod, initializer, true)) {
            anchor = replaceAll
                ? RefactoringUtil.getAnchorElementForMultipleExpressions(occurrences, setupMethod)
                : PsiTreeUtil.getParentOfType(initializer, PsiStatement.class);
        }

        PsiExpressionStatement expressionStatement =
            (PsiExpressionStatement) JavaPsiFacade.getInstance(parentClass.getProject()).getElementFactory()
                .createStatementFromText(field.getName() + "= expr;", null);
        PsiAssignmentExpression expr = (PsiAssignmentExpression) expressionStatement.getExpression();
        PsiExpression rExpression = expr.getRExpression();
        LOG.assertTrue(rExpression != null);
        rExpression.replace(initializer);

        PsiCodeBlock body = setupMethod.getBody();
        assert body != null;
        body.addBefore(expressionStatement, anchor);
    }

    @RequiredWriteAction
    private static void addInitializationToConstructors(
        PsiExpression initializerExpression,
        PsiField field,
        PsiMethod enclosingConstructor,
        PsiClass parentClass
    ) {
        try {
            PsiClass aClass = field.getContainingClass();
            PsiMethod[] constructors = aClass.getConstructors();

            boolean added = false;
            for (PsiMethod constructor : constructors) {
                if (constructor == enclosingConstructor) {
                    continue;
                }
                PsiCodeBlock body = constructor.getBody();
                if (body == null) {
                    continue;
                }
                PsiStatement[] statements = body.getStatements();
                if (statements.length > 0
                    && statements[0] instanceof PsiExpressionStatement firstExpr
                    && firstExpr.getExpression() instanceof PsiMethodCallExpression call) {
                    String text = call.getMethodExpression().getText();
                    if ("this".equals(text)) {
                        continue;
                    }
                }
                PsiStatement assignment = createAssignment(field, initializerExpression, body.getLastChild(), parentClass);
                assignment = (PsiStatement) body.add(assignment);
                ChangeContextUtil.decodeContextInfo(
                    assignment,
                    field.getContainingClass(),
                    RefactoringChangeUtil.createThisExpression(field.getManager(), null)
                );
                added = true;
            }
            if (!added && enclosingConstructor == null) {
                PsiElementFactory factory = JavaPsiFacade.getInstance(field.getProject()).getElementFactory();
                PsiMethod constructor = (PsiMethod) aClass.add(factory.createConstructor());
                PsiCodeBlock body = constructor.getBody();
                PsiStatement assignment = createAssignment(field, initializerExpression, body.getLastChild(), parentClass);
                assignment = (PsiStatement) body.add(assignment);
                ChangeContextUtil.decodeContextInfo(assignment, field.getContainingClass(),
                    RefactoringChangeUtil.createThisExpression(field.getManager(), null)
                );
            }
        }
        catch (IncorrectOperationException e) {
            LOG.error(e);
        }
    }

    @RequiredWriteAction
    private static PsiField createField(
        String fieldName,
        PsiType type,
        PsiExpression initializerExpr,
        boolean includeInitializer,
        PsiClass parentClass
    ) {
        StringBuilder pattern = new StringBuilder();
        pattern.append("private int ");
        pattern.append(fieldName);
        if (includeInitializer) {
            pattern.append("=0");
        }
        pattern.append(";");
        PsiManager psiManager = parentClass.getManager();
        PsiElementFactory factory = JavaPsiFacade.getInstance(psiManager.getProject()).getElementFactory();
        try {
            PsiField field = factory.createFieldFromText(pattern.toString(), null);
            field = (PsiField) CodeStyleManager.getInstance(psiManager.getProject()).reformat(field);
            field.getTypeElement().replace(factory.createTypeElement(type));
            if (includeInitializer) {
                field.getInitializer().replace(initializerExpr);
            }
            return field;
        }
        catch (IncorrectOperationException e) {
            LOG.error(e);
            return null;
        }
    }

    @RequiredWriteAction
    private static PsiStatement createAssignment(
        PsiField field,
        PsiExpression initializerExpr,
        PsiElement context,
        PsiClass parentClass
    ) {
        try {
            String pattern = "x=0;";
            PsiManager psiManager = parentClass.getManager();
            PsiElementFactory factory = JavaPsiFacade.getInstance(psiManager.getProject()).getElementFactory();
            PsiExpressionStatement statement = (PsiExpressionStatement) factory.createStatementFromText(pattern, null);
            statement = (PsiExpressionStatement) CodeStyleManager.getInstance(psiManager.getProject()).reformat(statement);

            PsiAssignmentExpression expr = (PsiAssignmentExpression) statement.getExpression();
            PsiExpression rExpression = expr.getRExpression();
            LOG.assertTrue(rExpression != null);
            rExpression.replace(initializerExpr);
            PsiReferenceExpression fieldReference = RenameJavaVariableProcessor.createMemberReference(field, context);
            expr.getLExpression().replace(fieldReference);

            return statement;
        }
        catch (IncorrectOperationException e) {
            LOG.error(e);
            return null;
        }
    }

    protected abstract boolean accept(ElementToWorkOn elementToWorkOn);

    protected ElementToWorkOn.ElementsProcessor<ElementToWorkOn> getElementProcessor(Project project, final Editor editor) {
        return new ElementToWorkOn.ElementsProcessor<>() {
            @Override
            public boolean accept(ElementToWorkOn el) {
                return BaseExpressionToFieldHandler.this.accept(el);
            }

            @Override
            @RequiredUIAccess
            public void pass(ElementToWorkOn elementToWorkOn) {
                if (elementToWorkOn == null) {
                    return;
                }

                boolean hasRunTemplate = LookupManager.getActiveLookup(editor) == null;
                if (elementToWorkOn.getExpression() == null) {
                    PsiLocalVariable localVariable = elementToWorkOn.getLocalVariable();
                    boolean result = invokeImpl(project, localVariable, editor) && hasRunTemplate;
                    if (result) {
                        editor.getSelectionModel().removeSelection();
                    }
                }
                else if (invokeImpl(project, elementToWorkOn.getExpression(), editor) && hasRunTemplate) {
                    editor.getSelectionModel().removeSelection();
                }
            }
        };
    }

    protected abstract LocalizeValue getRefactoringName();

    public static class Settings {
        private final String myFieldName;
        private final PsiType myForcedType;

        private final boolean myReplaceAll;
        private final boolean myDeclareStatic;
        private final boolean myDeclareFinal;
        private final InitializationPlace myInitializerPlace;
        private final String myVisibility;
        private final boolean myDeleteLocalVariable;
        private final TargetDestination myTargetClass;
        private final boolean myAnnotateAsNonNls;
        private final boolean myIntroduceEnumConstant;
        private final PsiExpression mySelectedExpr;
        private PsiExpression[] myOccurrences;

        public PsiLocalVariable getLocalVariable() {
            return myLocalVariable;
        }

        public boolean isDeleteLocalVariable() {
            return myDeleteLocalVariable;
        }

        private final PsiLocalVariable myLocalVariable;

        public String getFieldName() {
            return myFieldName;
        }

        public boolean isDeclareStatic() {
            return myDeclareStatic;
        }

        public boolean isDeclareFinal() {
            return myDeclareFinal;
        }

        public InitializationPlace getInitializerPlace() {
            return myInitializerPlace;
        }

        public String getFieldVisibility() {
            return myVisibility;
        }

        @Nullable
        public PsiClass getDestinationClass() {
            return myTargetClass != null ? myTargetClass.getTargetClass() : null;
        }

        public PsiType getForcedType() {
            return myForcedType;
        }

        public boolean isReplaceAll() {
            return myReplaceAll;
        }

        public boolean isAnnotateAsNonNls() {
            return myAnnotateAsNonNls;
        }

        public boolean isIntroduceEnumConstant() {
            return myIntroduceEnumConstant;
        }

        public Settings(
            String fieldName,
            PsiExpression selectedExpr,
            PsiExpression[] occurrences,
            boolean replaceAll,
            boolean declareStatic, boolean declareFinal,
            InitializationPlace initializerPlace, String visibility, PsiLocalVariable localVariableToRemove, PsiType forcedType,
            boolean deleteLocalVariable,
            TargetDestination targetDestination,
            boolean annotateAsNonNls,
            boolean introduceEnumConstant
        ) {
            myFieldName = fieldName;
            myOccurrences = occurrences;
            mySelectedExpr = selectedExpr;
            myReplaceAll = replaceAll;
            myDeclareStatic = declareStatic;
            myDeclareFinal = declareFinal;
            myInitializerPlace = initializerPlace;
            myVisibility = visibility;
            myLocalVariable = localVariableToRemove;
            myDeleteLocalVariable = deleteLocalVariable;
            myForcedType = forcedType;
            myTargetClass = targetDestination;
            myAnnotateAsNonNls = annotateAsNonNls;
            myIntroduceEnumConstant = introduceEnumConstant;
        }

        public Settings(
            String fieldName,
            PsiExpression selectedExpression,
            PsiExpression[] occurrences,
            boolean replaceAll,
            boolean declareStatic, boolean declareFinal,
            InitializationPlace initializerPlace, String visibility, PsiLocalVariable localVariableToRemove, PsiType forcedType,
            boolean deleteLocalVariable,
            PsiClass targetClass,
            boolean annotateAsNonNls,
            boolean introduceEnumConstant
        ) {
            this(
                fieldName,
                selectedExpression,
                occurrences,
                replaceAll,
                declareStatic,
                declareFinal,
                initializerPlace,
                visibility,
                localVariableToRemove,
                forcedType,
                deleteLocalVariable,
                new TargetDestination(targetClass),
                annotateAsNonNls,
                introduceEnumConstant
            );
        }

        public PsiExpression getSelectedExpr() {
            return mySelectedExpr;
        }

        public PsiExpression[] getOccurrences() {
            return myOccurrences;
        }

        public void setOccurrences(PsiExpression[] occurrences) {
            myOccurrences = occurrences;
        }
    }

    public static class TargetDestination {
        private final String myQualifiedName;
        private final Project myProject;

        private PsiClass myParentClass;
        private PsiClass myTargetClass;
        private @Nullable PsiDirectory myChosenDirectory;

        public TargetDestination(String qualifiedName, PsiClass parentClass) {
            myQualifiedName = qualifiedName;
            myParentClass = parentClass;
            myProject = parentClass.getProject();
        }

        public TargetDestination(PsiClass targetClass) {
            myTargetClass = targetClass;
            myQualifiedName = targetClass.getQualifiedName();
            myProject = targetClass.getProject();
        }

        /**
         * Asks the user for the directory of the class still to be created when its package spans several directories.
         * Without an answer the class is not created and the field goes to the parent class.
         */
        @RequiredUIAccess
        public CompletableFuture<@Nullable PsiDirectory> chooseDirectoryAsync() {
            if (myTargetClass != null) {
                return CompletableFuture.completedFuture(null);
            }
            String packageName = StringUtil.getPackageName(myQualifiedName);
            if (Comparing.strEqual(myParentClass.getQualifiedName(), packageName)) {
                return CompletableFuture.completedFuture(null);
            }
            PsiJavaPackage psiPackage = JavaPsiFacade.getInstance(myProject).findPackage(packageName);
            if (psiPackage == null) {
                return CompletableFuture.completedFuture(null);
            }
            PsiDirectory[] directories = psiPackage.getDirectories(GlobalSearchScope.allScope(myProject));
            if (directories.length <= 1) {
                return CompletableFuture.completedFuture(null);
            }
            return DirectoryChooserUtil.chooseDirectoryAsync(directories, null, myProject, new HashMap<>())
                .thenApply(directory -> {
                    myChosenDirectory = directory;
                    return directory;
                });
        }

        /**
         * The class to put the field into, created when it does not exist yet - in the directory {@link #chooseDirectoryAsync()}
         * asked for when its package spans several directories.
         */
        @Nullable
        public PsiClass getTargetClass() {
            if (myTargetClass != null) {
                return myTargetClass;
            }
            String packageName = StringUtil.getPackageName(myQualifiedName);
            String shortName = StringUtil.getShortName(myQualifiedName);
            if (Comparing.strEqual(myParentClass.getQualifiedName(), packageName)) {
                myTargetClass = (PsiClass) myParentClass.add(JavaPsiFacade.getElementFactory(myProject).createClass(shortName));
                return myTargetClass;
            }
            PsiJavaPackage psiPackage = JavaPsiFacade.getInstance(myProject).findPackage(packageName);
            PsiDirectory psiDirectory;
            if (psiPackage != null) {
                PsiDirectory[] directories = psiPackage.getDirectories(GlobalSearchScope.allScope(myProject));
                psiDirectory = directories.length > 1 ? myChosenDirectory : directories[0];
            }
            else {
                psiDirectory = PackageUtil.findOrCreateDirectoryForPackage(
                    myProject,
                    packageName,
                    myParentClass.getContainingFile().getContainingDirectory(),
                    false
                );
            }
            myTargetClass = psiDirectory != null ? JavaDirectoryService.getInstance().createClass(psiDirectory, shortName) : null;
            return myTargetClass;
        }
    }

    public static class ConvertToFieldRunnable implements Runnable {
        private PsiExpression mySelectedExpr;
        private final Settings mySettings;
        private final PsiElement myAnchorElement;
        private final Project myProject;
        private final String myFieldName;
        private final PsiType myType;
        private final PsiExpression[] myOccurrences;
        private final boolean myReplaceAll;
        private final OccurrenceManager myOccurrenceManager;
        private final PsiElement myAnchorStatementIfAll;
        private final PsiElement myAnchorElementIfOne;
        private final Boolean myOutOfCodeBlockExtraction;
        private final PsiElement myElement;
        private boolean myDeleteSelf;
        private final Editor myEditor;
        private final PsiClass myParentClass;

        private PsiField myField;

        @RequiredReadAction
        public ConvertToFieldRunnable(
            PsiExpression selectedExpr,
            Settings settings,
            PsiType type,
            PsiExpression[] occurrences,
            OccurrenceManager occurrenceManager,
            PsiElement anchorStatementIfAll,
            PsiElement anchorElementIfOne,
            Editor editor,
            PsiClass parentClass
        ) {
            mySelectedExpr = selectedExpr;
            mySettings = settings;
            myAnchorElement = settings.isReplaceAll() ? anchorStatementIfAll : anchorElementIfOne;
            myProject = selectedExpr.getProject();
            myFieldName = settings.getFieldName();
            myType = type;
            myOccurrences = occurrences;
            myReplaceAll = settings.isReplaceAll();
            myOccurrenceManager = occurrenceManager;
            myAnchorStatementIfAll = anchorStatementIfAll;
            myAnchorElementIfOne = anchorElementIfOne;
            myOutOfCodeBlockExtraction = selectedExpr.getUserData(ElementToWorkOn.OUT_OF_CODE_BLOCK);
            myDeleteSelf = myOutOfCodeBlockExtraction != null;
            myElement = getPhysicalElement(selectedExpr);
            if (myElement.getParent() instanceof PsiExpressionStatement
                && getNormalizedAnchor(myAnchorElement).equals(myAnchorElement)
                && selectedExpr.isPhysical()) {
                PsiStatement statement = (PsiStatement) myElement.getParent();
                if (statement.getParent() instanceof PsiCodeBlock) {
                    myDeleteSelf = true;
                }
            }

            myEditor = editor;
            myParentClass = parentClass;
        }

        @Override
        @RequiredWriteAction
        public void run() {
            try {
                InitializationPlace initializerPlace = mySettings.getInitializerPlace();
                PsiLocalVariable localVariable = mySettings.getLocalVariable();
                boolean deleteLocalVariable = mySettings.isDeleteLocalVariable();
                @Nullable PsiExpression initializer = null;
                if (localVariable != null) {
                    initializer = localVariable.getInitializer();
                }
                else if (!(mySelectedExpr instanceof PsiReferenceExpression refExpr && refExpr.resolve() == null)) {
                    initializer = mySelectedExpr;
                }

                initializer = IntroduceVariableBase.replaceExplicitWithDiamondWhenApplicable(initializer, myType);

                PsiMethod enclosingConstructor = getEnclosingConstructor(myParentClass, myAnchorElement);
                PsiClass destClass = mySettings.getDestinationClass() == null ? myParentClass : mySettings.getDestinationClass();

                if (!CommonRefactoringUtil.checkReadOnlyStatus(myProject, destClass.getContainingFile())) {
                    return;
                }

                if (initializer != null) {
                    ChangeContextUtil.encodeContextInfo(initializer, true);
                }
                myField = mySettings.isIntroduceEnumConstant() ? EnumConstantsUtil.createEnumConstant(destClass, myFieldName, initializer) :
                    createField(
                        myFieldName,
                        myType,
                        initializer,
                        initializerPlace == InitializationPlace.IN_FIELD_DECLARATION && initializer != null,
                        myParentClass
                    );

                setModifiers(myField, mySettings);
                PsiElement finalAnchorElement = null;
                if (destClass == myParentClass) {
                    finalAnchorElement = myAnchorElement;
                    while (finalAnchorElement != null) {
                        PsiElement parent = finalAnchorElement.getParent();
                        if (parent == destClass) {
                            break;
                        }
                        finalAnchorElement = parent;
                    }
                }
                PsiMember anchorMember = finalAnchorElement instanceof PsiMember member ? member : null;

                if (anchorMember instanceof PsiEnumConstant enumConst && destClass == enumConst.getContainingClass()) {
                    String initialName = "Constants";
                    String constantsClassName = initialName;

                    PsiClass innerClass = destClass.findInnerClassByName(constantsClassName, true);
                    if (innerClass == null || !isConstantsClass(innerClass)) {
                        int i = 1;
                        while (destClass.findInnerClassByName(constantsClassName, true) != null) {
                            constantsClassName = initialName + i++;
                        }

                        PsiClass psiClass = JavaPsiFacade.getElementFactory(myProject).createClass(constantsClassName);
                        PsiUtil.setModifierProperty(psiClass, PsiModifier.PRIVATE, true);
                        PsiUtil.setModifierProperty(psiClass, PsiModifier.STATIC, true);
                        destClass = (PsiClass) destClass.add(psiClass);
                    }
                    else {
                        destClass = innerClass;
                    }
                    anchorMember = null;
                }
                myField = appendField(initializer, initializerPlace, destClass, myParentClass, myField, anchorMember);
                if (!mySettings.isIntroduceEnumConstant()) {
                    VisibilityUtil.fixVisibility(myOccurrences, myField, mySettings.getFieldVisibility());
                }
                PsiStatement assignStatement = null;
                PsiElement anchorElementHere = null;
                if (initializerPlace == InitializationPlace.IN_CURRENT_METHOD && initializer != null ||
                    initializerPlace == InitializationPlace.IN_CONSTRUCTOR && enclosingConstructor != null && initializer != null) {
                    if (myReplaceAll) {
                        if (enclosingConstructor != null) {
                            PsiElement anchorInConstructor = RefactoringUtil.getAnchorElementForMultipleExpressions(
                                mySettings.myOccurrences,
                                enclosingConstructor
                            );
                            anchorElementHere = anchorInConstructor != null ? anchorInConstructor : myAnchorStatementIfAll;
                        }
                        else {
                            anchorElementHere = myAnchorStatementIfAll;
                        }
                    }
                    else {
                        anchorElementHere = myAnchorElementIfOne;
                    }
                    assignStatement = createAssignment(myField, initializer, anchorElementHere, myParentClass);
                    if (anchorElementHere != null && !RefactoringUtil.isLoopOrIf(anchorElementHere.getParent())) {
                        anchorElementHere.getParent().addBefore(assignStatement, getNormalizedAnchor(anchorElementHere));
                    }
                }
                if (initializerPlace == InitializationPlace.IN_CONSTRUCTOR && initializer != null) {
                    addInitializationToConstructors(initializer, myField, enclosingConstructor, myParentClass);
                }
                if (initializerPlace == InitializationPlace.IN_SETUP_METHOD && initializer != null) {
                    addInitializationToSetUp(initializer, myField, myOccurrences, myReplaceAll, myParentClass);
                }
                if (mySelectedExpr.getParent() instanceof PsiParenthesizedExpression) {
                    mySelectedExpr = (PsiExpression) mySelectedExpr.getParent();
                }
                if (myOutOfCodeBlockExtraction != null) {
                    int endOffset = mySelectedExpr.getUserData(ElementToWorkOn.TEXT_RANGE).getEndOffset();
                    PsiElement endElement = myElement.getContainingFile().findElementAt(endOffset);
                    while (true) {
                        PsiElement parent = endElement.getParent();
                        if (parent instanceof PsiClass) {
                            break;
                        }
                        endElement = parent;
                    }
                    PsiElement last = PsiTreeUtil.skipSiblingsBackward(endElement, PsiWhiteSpace.class);
                    if (last.getTextRange().getStartOffset() < myElement.getTextRange().getStartOffset()) {
                        last = myElement;
                    }
                    myElement.getParent().deleteChildRange(myElement, last);
                }
                else if (myDeleteSelf) {
                    myElement.getParent().delete();
                }

                if (myReplaceAll) {
                    List<PsiElement> array = new ArrayList<>();
                    for (PsiExpression occurrence : myOccurrences) {
                        if (occurrence instanceof PsiExpression) {
                            occurrence = RefactoringUtil.outermostParenthesizedExpression(occurrence);
                        }
                        if (myDeleteSelf && occurrence.equals(mySelectedExpr)) {
                            continue;
                        }
                        PsiElement replaced = RefactoringUtil.replaceOccurenceWithFieldRef(occurrence, myField, destClass);
                        if (replaced != null) {
                            array.add(replaced);
                        }
                    }

                    if (myEditor != null && !myProject.getApplication().isUnitTestMode()) {
                        PsiElement[] exprsToHighlight = PsiUtilBase.toPsiElementArray(array);
                        HighlightManager highlightManager = HighlightManager.getInstance(myProject);
                        highlightManager.addOccurrenceHighlights(
                            myEditor,
                            exprsToHighlight,
                            EditorColors.SEARCH_RESULT_ATTRIBUTES,
                            true,
                            null
                        );
                    }
                }
                else if (!myDeleteSelf) {
                    mySelectedExpr = RefactoringUtil.outermostParenthesizedExpression(mySelectedExpr);
                    RefactoringUtil.replaceOccurenceWithFieldRef(mySelectedExpr, myField, destClass);
                }

                if (anchorElementHere != null && RefactoringUtil.isLoopOrIf(anchorElementHere.getParent())) {
                    RefactoringUtil.putStatementInLoopBody(assignStatement, anchorElementHere.getParent(), anchorElementHere);
                }


                if (localVariable != null) {
                    if (deleteLocalVariable) {
                        localVariable.normalizeDeclaration();
                        localVariable.getParent().delete();
                    }
                }

                if (initializer != null) {
                    ChangeContextUtil.clearContextInfo(initializer);
                }
            }
            catch (IncorrectOperationException e) {
                LOG.error(e);
            }
        }

        static boolean isConstantsClass(PsiClass innerClass) {
            if (innerClass.getMethods().length != 0) {
                return false;
            }
            for (PsiField field : innerClass.getFields()) {
                if (!field.isStatic() || !field.isFinal()) {
                    return false;
                }
            }
            return true;
        }

        @RequiredWriteAction
        static PsiField appendField(
            PsiExpression initializer,
            InitializationPlace initializerPlace,
            PsiClass destClass,
            PsiClass parentClass,
            PsiField psiField,
            PsiMember anchorMember
        ) {
            return appendField(
                destClass,
                psiField,
                anchorMember,
                initializerPlace == InitializationPlace.IN_FIELD_DECLARATION ? checkForwardRefs(initializer, parentClass) : null
            );
        }

        @RequiredWriteAction
        public static PsiField appendField(
            PsiClass destClass,
            PsiField psiField,
            PsiElement anchorMember,
            PsiField forwardReference
        ) {
            PsiClass parentClass = PsiTreeUtil.getParentOfType(anchorMember, PsiClass.class);

            if (anchorMember instanceof PsiField field
                && anchorMember.getParent() == parentClass
                && destClass == parentClass
                && field.isStatic() == psiField.isStatic()) {
                return (PsiField) destClass.addBefore(psiField, anchorMember);
            }
            else if (anchorMember instanceof PsiClassInitializer
                && anchorMember.getParent() == parentClass
                && destClass == parentClass) {
                PsiField field = (PsiField) destClass.addBefore(psiField, anchorMember);
                destClass.addBefore(CodeEditUtil.createLineFeed(field.getManager()), anchorMember);
                return field;
            }
            else if (forwardReference != null) {
                return forwardReference.getParent() == destClass
                    ? (PsiField) destClass.addAfter(psiField, forwardReference)
                    : (PsiField) forwardReference.getParent().addAfter(psiField, forwardReference);
            }
            else {
                return (PsiField) destClass.add(psiField);
            }
        }

        @Nullable
        private static PsiField checkForwardRefs(@Nullable final PsiExpression initializer, final PsiClass parentClass) {
            if (initializer == null) {
                return null;
            }
            final PsiField[] refConstantFields = new PsiField[1];
            initializer.accept(new JavaRecursiveElementWalkingVisitor() {
                @Override
                @RequiredReadAction
                public void visitReferenceExpression(PsiReferenceExpression expression) {
                    super.visitReferenceExpression(expression);
                    PsiElement resolve = expression.resolve();
                    if (resolve instanceof PsiField field
                        && PsiTreeUtil.isAncestor(parentClass, field, false)
                        && field.hasInitializer()
                        && !PsiTreeUtil.isAncestor(initializer, field, false)) {
                        if (refConstantFields[0] == null || refConstantFields[0].getTextOffset() < field.getTextOffset()) {
                            refConstantFields[0] = field;
                        }
                    }
                }
            });
            return refConstantFields[0];
        }

        public PsiField getField() {
            return myField;
        }
    }
}
