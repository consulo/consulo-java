/*
 * Copyright 2000-2013 JetBrains s.r.o.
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
package com.intellij.java.impl.refactoring.changeSignature;

import com.intellij.java.impl.refactoring.changeSignature.inCallers.JavaCallerChooser;
import com.intellij.java.impl.refactoring.ui.JavaComboBoxVisibilityPanel;
import com.intellij.java.impl.refactoring.util.CanonicalTypes;
import com.intellij.java.impl.refactoring.util.RefactoringUtil;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.java.language.psi.codeStyle.VariableKind;
import com.intellij.java.language.util.VisibilityUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.util.matcher.PlainPrefixMatcher;
import consulo.language.editor.WriteCommandAction;
import consulo.language.editor.completion.CompletionParameters;
import consulo.language.editor.completion.CompletionResultSet;
import consulo.language.editor.completion.lookup.CharFilter;
import consulo.language.editor.completion.lookup.LookupElementBuilder;
import consulo.language.editor.refactoring.BaseRefactoringProcessor;
import consulo.language.editor.refactoring.changeSignature.CallerChooserBase;
import consulo.language.editor.refactoring.changeSignature.ChangeSignatureDialogBase;
import consulo.language.editor.refactoring.changeSignature.FormParameterRowEditor;
import consulo.language.editor.refactoring.changeSignature.MethodDescriptor;
import consulo.language.editor.refactoring.changeSignature.MethodNodeBase;
import consulo.language.editor.refactoring.changeSignature.ParameterRowEditor;
import consulo.language.editor.refactoring.changeSignature.ParameterTableModelItemBase;
import consulo.language.editor.refactoring.changeSignature.RowEditorTable;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.rename.SuggestedNameInfo;
import consulo.language.editor.ui.VisibilityPanelBase;
import consulo.language.editor.ui.textCompletion.TextCompletionProvider;
import consulo.language.file.LanguageFileType;
import consulo.language.psi.PsiCodeFragment;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.MessageBoxes;
import consulo.ui.Table;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.usage.UsageInfo;
import consulo.util.lang.Comparing;
import consulo.util.lang.Pair;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static consulo.language.editor.refactoring.changeSignature.ChangeSignatureHandler.REFACTORING_NAME;

/**
 * @author Konstantin Bulenkov
 */
public class JavaChangeSignatureDialog extends ChangeSignatureDialogBase<
    ParameterInfoImpl,
    PsiMethod,
    String,
    JavaMethodDescriptor,
    ParameterTableModelItemBase<ParameterInfoImpl>
    > {

    private static final LocalizeValue DEFAULT_VALUE_MISSING =
        LocalizeValue.localizeTODO("Default value is missing. Method calls will contain blanks instead of the new parameter value.");

    private final RowEditorTable<ExceptionItem> myExceptionsTable;
    private final int myOldExceptionsCount;
    private final Set<PsiCodeFragment> myConfirmedUnresolvedTypes = new HashSet<>();

    protected @Nullable Set<PsiMethod> myMethodsToPropagateExceptions;

    private @Nullable MethodNodeBase<PsiMethod> myExceptionPropagationRoot;

    private record ExceptionItem(JavaThrownExceptionInfo info, PsiTypeCodeFragment typeCodeFragment) {
    }

    private static final class JavaParameterItem extends ParameterTableModelItemBase<ParameterInfoImpl> {
        private JavaParameterItem(ParameterInfoImpl parameter, PsiTypeCodeFragment typeCodeFragment, PsiCodeFragment defaultValueCodeFragment) {
            super(parameter, typeCodeFragment, defaultValueCodeFragment);
        }

        @Override
        public boolean isEllipsisType() {
            return getFragmentType(typeCodeFragment) instanceof PsiEllipsisType;
        }
    }

    @RequiredUIAccess
    public JavaChangeSignatureDialog(Project project, PsiMethod method, boolean allowDelegation, @Nullable PsiElement context) {
        this(project, new JavaMethodDescriptor(method), allowDelegation, context);
    }

    @RequiredUIAccess
    protected JavaChangeSignatureDialog(
        Project project,
        JavaMethodDescriptor descriptor,
        boolean allowDelegation,
        @Nullable PsiElement context
    ) {
        super(project, descriptor, allowDelegation, context);

        PsiReferenceList throwsList = descriptor.getMethod().getThrowsList();
        PsiClassType[] types = throwsList.getReferencedTypes();
        List<ExceptionItem> exceptions = new ArrayList<>(types.length);
        for (int i = 0; i < types.length; i++) {
            CanonicalTypes.Type typeWrapper = CanonicalTypes.createTypeWrapper(types[i]);
            PsiTypeCodeFragment fragment = createExceptionTypeCodeFragment(typeWrapper.getTypeText(), throwsList);
            typeWrapper.addImportsTo(fragment);
            exceptions.add(new ExceptionItem(new JavaThrownExceptionInfo(i, types[i]), fragment));
        }
        myExceptionsTable = new ExceptionsTable();
        myExceptionsTable.setItems(exceptions);
        myOldExceptionsCount = types.length;
    }

    @RequiredUIAccess
    public static JavaChangeSignatureDialog createAndPreselectNew(
        Project project,
        PsiMethod method,
        List<? extends ParameterInfoImpl> parameterInfos,
        boolean allowDelegation,
        @Nullable PsiReferenceExpression refExpr
    ) {
        return createAndPreselectNew(project, method, parameterInfos, allowDelegation, refExpr, null);
    }

    @RequiredUIAccess
    public static JavaChangeSignatureDialog createAndPreselectNew(
        Project project,
        PsiMethod method,
        List<? extends ParameterInfoImpl> parameterInfos,
        boolean allowDelegation,
        @Nullable PsiReferenceExpression refExpr,
        @Nullable Consumer<? super List<ParameterInfoImpl>> callback
    ) {
        return new JavaChangeSignatureDialog(project, method, allowDelegation, refExpr) {
            @Override
            @RequiredUIAccess
            protected void customizeParametersTable(Table<ParameterTableModelItemBase<ParameterInfoImpl>> table) {
                super.customizeParametersTable(table);
                for (ParameterTableModelItemBase<ParameterInfoImpl> item : getItems()) {
                    if (item.parameter.getOldIndex() < 0) {
                        table.select(item);
                        return;
                    }
                }
            }

            @Override
            @RequiredReadAction
            protected BaseRefactoringProcessor createRefactoringProcessor() {
                List<ParameterInfoImpl> parameters = getParameters();
                return new ChangeSignatureProcessor(
                    myProject,
                    myMethod.getMethod(),
                    isGenerateDelegate(),
                    getVisibility(),
                    getMethodName(),
                    getReturnType(),
                    parameters.toArray(new ParameterInfoImpl[0]),
                    getExceptions(),
                    myMethodsToPropagateParameters,
                    myMethodsToPropagateExceptions
                ) {
                    @Override
                    protected void performRefactoring(UsageInfo[] usages) {
                        super.performRefactoring(usages);
                        if (callback != null) {
                            callback.accept(getParameters());
                        }
                    }
                };
            }
        };
    }

    @Override
    protected LanguageFileType getFileType() {
        return JavaFileType.INSTANCE;
    }

    @Override
    @RequiredUIAccess
    protected VisibilityPanelBase<String> createVisibilityControl() {
        return new JavaComboBoxVisibilityPanel();
    }

    @Override
    @RequiredReadAction
    protected ParameterTableModelItemBase<ParameterInfoImpl> createItem(@Nullable ParameterInfoImpl parameter) {
        ParameterInfoImpl info = parameter != null ? parameter : new ParameterInfoImpl(-1);
        JavaCodeFragmentFactory factory = JavaCodeFragmentFactory.getInstance(myProject);
        PsiTypeCodeFragment typeCodeFragment = factory.createTypeCodeFragment(
            info.getTypeText(),
            myMethod.getMethod().getParameterList(),
            true,
            JavaCodeFragmentFactory.ALLOW_ELLIPSIS
        );
        CanonicalTypes.Type typeWrapper = info.getTypeWrapper();
        if (typeWrapper != null) {
            typeWrapper.addImportsTo(typeCodeFragment);
        }
        PsiExpressionCodeFragment defaultValueCodeFragment =
            factory.createExpressionCodeFragment(info.getDefaultValue(), myDefaultValueContext, null, true);
        defaultValueCodeFragment.setVisibilityChecker(JavaCodeFragment.VisibilityChecker.EVERYTHING_VISIBLE);
        return new JavaParameterItem(info, typeCodeFragment, defaultValueCodeFragment);
    }

    @Override
    protected boolean isEmptyRow(ParameterTableModelItemBase<ParameterInfoImpl> item) {
        return StringUtil.isEmpty(item.parameter.getName()) && StringUtil.isEmpty(item.parameter.getTypeText());
    }

    @Override
    protected boolean isPropagateParametersSupported() {
        return true;
    }

    @Override
    @RequiredUIAccess
    protected LocalizeValue getRowPresentation(ParameterTableModelItemBase<ParameterInfoImpl> item) {
        LocalizeValue text = LocalizeValue.of(getFragmentText(item.typeCodeFragment) + " " + item.parameter.getName());
        String defaultValue = getFragmentText(item.defaultValueCodeFragment);
        boolean hasDefaultValue = !defaultValue.isEmpty();
        boolean useAnyVar = item.parameter.isUseAnySingleVariable();
        if (!hasDefaultValue && !useAnyVar) {
            return text;
        }

        List<LocalizeValue> tail = new ArrayList<>();
        if (hasDefaultValue) {
            tail.add(LocalizeValue.localizeTODO("default value = " + defaultValue));
        }
        if (useAnyVar) {
            tail.add(LocalizeValue.localizeTODO("Use any var."));
        }
        return LocalizeValue.join(
            text,
            LocalizeValue.of(" // "),
            LocalizeValue.joinWithSeparator(LocalizeValue.of("; "), tail.toArray(LocalizeValue[]::new))
        );
    }

    @Override
    @RequiredUIAccess
    protected ParameterRowEditor createRowEditor(ParameterTableModelItemBase<ParameterInfoImpl> item) {
        FormParameterRowEditor editor = new FormParameterRowEditor(myProject);
        editor.addCodeFragment(RefactoringLocalize.columnNameType(), item.typeCodeFragment, getFileType());
        editor.addText(
            RefactoringLocalize.columnNameName(),
            editor.newEditorBox()
                .text(item.parameter.getName())
                .fileType(getFileType())
                .completion(new ParameterNameCompletionProvider(item.typeCodeFragment)),
            item.parameter::setName
        );

        if (!item.isEllipsisType() && item.parameter.getOldIndex() == -1) {
            editor.nextRow();
            if (item.defaultValueCodeFragment instanceof PsiExpressionCodeFragment expressionCodeFragment) {
                expressionCodeFragment.setExpectedType(getFragmentType(item.typeCodeFragment));
            }
            editor.addCodeFragment(RefactoringLocalize.columnNameDefaultValue(), item.defaultValueCodeFragment, getFileType());

            if (!isGenerateDelegate()) {
                editor.addCheckBox(
                    LocalizeValue.localizeTODO("&Use Any Var"),
                    item.parameter.isUseAnySingleVariable(),
                    item.parameter::setUseAnySingleVariable
                );
            }
        }
        return editor;
    }

    @Override
    @RequiredUIAccess
    protected List<Pair<LocalizeValue, Component>> createAdditionalTabs() {
        Component component = myExceptionsTable.createComponent(new PropagateExceptionsAction());
        return List.of(Pair.create(RefactoringLocalize.changesignatureExceptionsPanelBorderTitle(), component));
    }

    protected boolean mayPropagateExceptions() {
        List<ExceptionItem> exceptions = myExceptionsTable.getItems();
        if (exceptions.size() <= myOldExceptionsCount) {
            return false;
        }

        for (int i = 0; i < myOldExceptionsCount; i++) {
            if (exceptions.get(i).info().getOldIndex() != i) {
                return false;
            }
        }
        return true;
    }

    @Override
    @RequiredUIAccess
    public void updateSignature() {
        super.updateSignature();
        setErrorText(hasMissingDefaultValue() ? DEFAULT_VALUE_MISSING : LocalizeValue.empty());
    }

    @Override
    @RequiredUIAccess
    protected void validateButtons() {
        super.validateButtons();
        if (getErrorText().isEmpty() && hasMissingDefaultValue()) {
            setErrorText(DEFAULT_VALUE_MISSING);
        }
    }

    @RequiredUIAccess
    private boolean hasMissingDefaultValue() {
        for (ParameterTableModelItemBase<ParameterInfoImpl> item : getItems()) {
            if (item.parameter.getOldIndex() < 0 && getFragmentText(item.defaultValueCodeFragment).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    @Override
    @RequiredUIAccess
    protected void invokeRefactoring(BaseRefactoringProcessor processor) {
        if (myMethodsToPropagateExceptions != null && !mayPropagateExceptions()) {
            myMethodsToPropagateExceptions = null;
            UIAccess uiAccess = UIAccess.current();
            MessageBoxes.okWarning(RefactoringLocalize.changesignatureExceptionsWontPropagate())
                .title(REFACTORING_NAME)
                .showAsync(getMessageOwner())
                .whenComplete((value, error) -> uiAccess.give(() -> super.invokeRefactoring(processor)));
            return;
        }
        super.invokeRefactoring(processor);
    }

    @Override
    @RequiredReadAction
    protected BaseRefactoringProcessor createRefactoringProcessor() {
        List<ParameterInfoImpl> parameters = getParameters();
        return new ChangeSignatureProcessor(
            myProject,
            myMethod.getMethod(),
            isGenerateDelegate(),
            getVisibility(),
            getMethodName(),
            getReturnType(),
            parameters.toArray(new ParameterInfoImpl[0]),
            getExceptions(),
            myMethodsToPropagateParameters,
            myMethodsToPropagateExceptions
        );
    }

    @RequiredReadAction
    protected CanonicalTypes.@Nullable Type getReturnType() {
        PsiType type = getFragmentType(myReturnTypeCodeFragment);
        return type == null ? null : CanonicalTypes.createTypeWrapper(type);
    }

    protected ThrownExceptionInfo[] getExceptions() {
        List<ExceptionItem> exceptions = myExceptionsTable.getItems();
        ThrownExceptionInfo[] result = new ThrownExceptionInfo[exceptions.size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = exceptions.get(i).info();
        }
        return result;
    }

    @Override
    @RequiredReadAction
    protected PsiCodeFragment createReturnTypeCodeFragment() {
        String returnTypeText = StringUtil.notNullize(myMethod.getReturnTypeText());
        JavaCodeFragmentFactory factory = JavaCodeFragmentFactory.getInstance(myProject);
        return factory.createTypeCodeFragment(returnTypeText, myMethod.getMethod(), true, JavaCodeFragmentFactory.ALLOW_VOID);
    }

    @Override
    protected @Nullable CallerChooserBase<PsiMethod> createCallerChooser(
        LocalizeValue title,
        @Nullable MethodNodeBase<PsiMethod> previousRoot,
        Consumer<Set<PsiMethod>> callback
    ) {
        return new JavaCallerChooser(myMethod.getMethod(), myProject, title, previousRoot, callback);
    }

    @Override
    @RequiredUIAccess
    protected @Nullable LocalizeValue validateAndCommitData() {
        PsiNameHelper nameHelper = PsiNameHelper.getInstance(myProject);
        PsiElementFactory factory = JavaPsiFacade.getInstance(myProject).getElementFactory();

        String name = getMethodName();
        if (!nameHelper.isIdentifier(name)) {
            return RefactoringLocalize.zeroIsNotALegalJavaIdentifier(name);
        }

        PsiCodeFragment returnTypeCodeFragment = myReturnTypeCodeFragment;
        if (myMethod.canChangeReturnType() == MethodDescriptor.ReadWriteOption.ReadWrite
            && returnTypeCodeFragment instanceof PsiTypeCodeFragment returnTypeFragment) {
            try {
                returnTypeFragment.getType();
            }
            catch (PsiTypeCodeFragment.TypeSyntaxException e) {
                focusReturnType();
                return RefactoringLocalize.changesignatureWrongReturnType(returnTypeFragment.getText());
            }
            catch (PsiTypeCodeFragment.NoTypeException e) {
                focusReturnType();
                return RefactoringLocalize.changesignatureNoReturnType();
            }
        }

        List<ParameterTableModelItemBase<ParameterInfoImpl>> items = getItems();
        int newParametersNumber = items.size();
        for (int i = 0; i < newParametersNumber; i++) {
            ParameterTableModelItemBase<ParameterInfoImpl> item = items.get(i);

            if (!nameHelper.isIdentifier(item.parameter.getName())) {
                return RefactoringLocalize.zeroIsNotALegalJavaIdentifier(item.parameter.getName());
            }

            PsiType type;
            try {
                type = ((PsiTypeCodeFragment) item.typeCodeFragment).getType();
            }
            catch (PsiTypeCodeFragment.TypeSyntaxException e) {
                return RefactoringLocalize.changesignatureWrongTypeForParameter(item.typeCodeFragment.getText(), item.parameter.getName());
            }
            catch (PsiTypeCodeFragment.NoTypeException e) {
                return RefactoringLocalize.changesignatureNoTypeForParameter(item.parameter.getName());
            }

            item.parameter.setType(type);

            if (type instanceof PsiEllipsisType && i != newParametersNumber - 1) {
                return RefactoringLocalize.changesignatureVarargNotLast();
            }

            if (item.parameter.oldParameterIndex < 0) {
                item.parameter.defaultValue = WriteCommandAction.runWriteCommandAction(
                    myProject,
                    (Supplier<String>) () -> JavaCodeStyleManager.getInstance(myProject)
                        .qualifyClassReferences(item.defaultValueCodeFragment)
                        .getText()
                );
                String defaultValue = item.parameter.defaultValue.trim();
                if (!(type instanceof PsiEllipsisType)) {
                    try {
                        if (!StringUtil.isEmpty(defaultValue)) {
                            factory.createExpressionFromText(defaultValue, null);
                        }
                    }
                    catch (IncorrectOperationException e) {
                        return LocalizeValue.ofNullable(e.getMessage());
                    }
                }
            }
        }

        for (ExceptionItem exception : myExceptionsTable.getItems()) {
            PsiTypeCodeFragment typeCodeFragment = exception.typeCodeFragment();
            try {
                PsiType type = typeCodeFragment.getType();
                if (!(type instanceof PsiClassType classType)) {
                    return RefactoringLocalize.changesignatureWrongTypeForException(typeCodeFragment.getText());
                }

                PsiClassType throwable = factory.createTypeByFQClassName(CommonClassNames.JAVA_LANG_THROWABLE, type.getResolveScope());
                if (!throwable.isAssignableFrom(type)) {
                    return RefactoringLocalize.changesignatureNotThrowableType(typeCodeFragment.getText());
                }
                exception.info().setType(classType);
            }
            catch (PsiTypeCodeFragment.TypeSyntaxException e) {
                return RefactoringLocalize.changesignatureWrongTypeForException(typeCodeFragment.getText());
            }
            catch (PsiTypeCodeFragment.NoTypeException e) {
                return RefactoringLocalize.changesignatureNoTypeForException();
            }
        }

        try {
            if (myMethod.canChangeReturnType() == MethodDescriptor.ReadWriteOption.ReadWrite
                && returnTypeCodeFragment instanceof PsiTypeCodeFragment returnTypeFragment
                && !myConfirmedUnresolvedTypes.contains(returnTypeFragment)
                && !RefactoringUtil.isResolvableType(returnTypeFragment.getType())) {
                confirmUnresolvedType(
                    returnTypeFragment,
                    RefactoringLocalize.changesignatureCannotResolveReturnType(returnTypeFragment.getText())
                );
                return EXIT_SILENTLY;
            }
            for (ParameterTableModelItemBase<ParameterInfoImpl> item : items) {
                if (!myConfirmedUnresolvedTypes.contains(item.typeCodeFragment)
                    && !RefactoringUtil.isResolvableType(((PsiTypeCodeFragment) item.typeCodeFragment).getType())) {
                    confirmUnresolvedType(
                        item.typeCodeFragment,
                        RefactoringLocalize.changesignatureCannotResolveParameterType(
                            item.typeCodeFragment.getText(),
                            item.parameter.getName()
                        )
                    );
                    return EXIT_SILENTLY;
                }
            }
        }
        catch (PsiTypeCodeFragment.IncorrectTypeException ignored) {
        }

        myConfirmedUnresolvedTypes.clear();
        return null;
    }

    @RequiredUIAccess
    private void confirmUnresolvedType(PsiCodeFragment fragment, LocalizeValue message) {
        UIAccess uiAccess = UIAccess.current();
        MessageBoxes.okCancel()
            .asWarning()
            .text(message)
            .title(RefactoringLocalize.changesignatureRefactoringName())
            .showAsync(getMessageOwner())
            .whenComplete((ok, error) -> {
                if (Boolean.TRUE.equals(ok)) {
                    uiAccess.give(() -> {
                        myConfirmedUnresolvedTypes.add(fragment);
                        doAction();
                    });
                }
                else {
                    uiAccess.give(myConfirmedUnresolvedTypes::clear);
                }
            });
    }

    @RequiredUIAccess
    private void focusReturnType() {
        if (myReturnTypeBox != null) {
            myReturnTypeBox.focus();
        }
    }

    private @Nullable Component getMessageOwner() {
        Table<ParameterTableModelItemBase<ParameterInfoImpl>> table = getTable();
        return table != null ? table : myNameBox;
    }

    @Override
    @RequiredReadAction
    protected String calculateSignature() {
        return doCalculateSignature(myMethod.getMethod());
    }

    @RequiredReadAction
    protected String doCalculateSignature(PsiMethod method) {
        StringBuilder buffer = new StringBuilder();
        PsiModifierList modifierList = method.getModifierList();
        String modifiers = modifierList.getText();
        String oldModifier = VisibilityUtil.getVisibilityModifier(modifierList);
        String newModifier = getVisibility();
        String newModifierStr = VisibilityUtil.getVisibilityString(newModifier);
        if (!Comparing.equal(newModifier, oldModifier)) {
            int index = modifiers.indexOf(oldModifier);
            if (index >= 0) {
                StringBuilder buf = new StringBuilder(modifiers);
                buf.replace(index, index + oldModifier.length() + (StringUtil.isEmpty(newModifierStr) ? 1 : 0), newModifierStr);
                modifiers = buf.toString();
            }
            else {
                if (!StringUtil.isEmpty(newModifierStr)) {
                    newModifierStr += " ";
                }
                modifiers = newModifierStr + modifiers;
            }
        }

        buffer.append(modifiers);
        if (modifiers.length() > 0
            && !StringUtil.endsWithChar(modifiers, '\n')
            && !StringUtil.endsWithChar(modifiers, '\r')
            && !StringUtil.endsWithChar(modifiers, ' ')) {
            buffer.append(" ");
        }

        if (!method.isConstructor()) {
            CanonicalTypes.Type type = getReturnType();
            if (type != null) {
                buffer.append(type.getTypeText());
            }
            buffer.append(" ");
        }
        buffer.append(getMethodName());
        buffer.append("(");

        int lineBreakIdx = buffer.lastIndexOf("\n");
        String indent = StringUtil.repeatSymbol(' ', lineBreakIdx >= 0 ? buffer.length() - lineBreakIdx - 1 : buffer.length());
        List<ParameterTableModelItemBase<ParameterInfoImpl>> items = getItems();
        int curIndent = indent.length();
        for (int i = 0; i < items.size(); i++) {
            ParameterTableModelItemBase<ParameterInfoImpl> item = items.get(i);
            if (i > 0) {
                buffer.append(",");
                buffer.append("\n");
                buffer.append(indent);
            }
            String text = item.typeCodeFragment.getText();
            buffer.append(text).append(" ");
            String name = item.parameter.getName();
            buffer.append(name);
            curIndent = indent.length() + text.length() + 1 + name.length();
        }
        buffer.append(")");

        List<ExceptionItem> exceptions = myExceptionsTable.getItems();
        if (!exceptions.isEmpty()) {
            buffer.append(" throws ");
            curIndent += 9;
            indent = StringUtil.repeatSymbol(' ', curIndent);
            for (int i = 0; i < exceptions.size(); i++) {
                String text = exceptions.get(i).typeCodeFragment().getText();
                if (i != 0) {
                    buffer.append(indent);
                }
                buffer.append(text);
                if (i < exceptions.size() - 1) {
                    buffer.append(",");
                }
                buffer.append("\n");
            }
        }

        return buffer.toString();
    }

    private PsiTypeCodeFragment createExceptionTypeCodeFragment(String typeText, PsiElement context) {
        JavaCodeFragmentFactory factory = JavaCodeFragmentFactory.getInstance(myProject);
        return factory.createTypeCodeFragment(typeText, context, true, JavaCodeFragmentFactory.ALLOW_ELLIPSIS);
    }

    private static @Nullable PsiType getFragmentType(@Nullable PsiCodeFragment fragment) {
        if (!(fragment instanceof PsiTypeCodeFragment typeCodeFragment)) {
            return null;
        }
        try {
            return typeCodeFragment.getType();
        }
        catch (PsiTypeCodeFragment.TypeSyntaxException | PsiTypeCodeFragment.NoTypeException e) {
            return null;
        }
    }

    private final class ParameterNameCompletionProvider implements TextCompletionProvider {
        private final PsiCodeFragment myTypeCodeFragment;

        private ParameterNameCompletionProvider(PsiCodeFragment typeCodeFragment) {
            myTypeCodeFragment = typeCodeFragment;
        }

        @Override
        public @Nullable String getAdvertisement() {
            return null;
        }

        @Override
        public @Nullable String getPrefix(String text, int offset) {
            return text.substring(0, offset);
        }

        @Override
        public CompletionResultSet applyPrefixMatcher(CompletionResultSet result, String prefix) {
            return result.withPrefixMatcher(new PlainPrefixMatcher(prefix));
        }

        @Override
        public CharFilter.@Nullable Result acceptChar(char c) {
            return Character.isJavaIdentifierPart(c) ? CharFilter.Result.ADD_TO_PREFIX : CharFilter.Result.HIDE_LOOKUP;
        }

        @Override
        @RequiredReadAction
        public void fillCompletionVariants(CompletionParameters parameters, String prefix, CompletionResultSet result) {
            PsiType type = getFragmentType(myTypeCodeFragment);
            if (type == null) {
                return;
            }

            SuggestedNameInfo info = JavaCodeStyleManager.getInstance(myProject).suggestVariableName(VariableKind.PARAMETER, null, null, type);
            for (String variant : info.names) {
                result.addElement(LookupElementBuilder.create(variant).withLookupString(variant.toLowerCase()));
            }
        }
    }

    private final class ExceptionsTable extends RowEditorTable<ExceptionItem> {
        private ExceptionsTable() {
            super(JavaChangeSignatureDialog.this.myProject, "changeSignatureExceptions");
        }

        @Override
        @RequiredUIAccess
        protected ExceptionItem createItem() {
            return new ExceptionItem(
                new JavaThrownExceptionInfo(),
                createExceptionTypeCodeFragment("", myMethod.getMethod().getThrowsList())
            );
        }

        @Override
        @RequiredUIAccess
        protected ParameterRowEditor createRowEditor(ExceptionItem item) {
            FormParameterRowEditor editor = new FormParameterRowEditor(JavaChangeSignatureDialog.this.myProject);
            editor.addCodeFragment(RefactoringLocalize.columnNameType(), item.typeCodeFragment(), getFileType());
            return editor;
        }

        @Override
        @RequiredUIAccess
        protected LocalizeValue getRowPresentation(ExceptionItem item) {
            return LocalizeValue.of(getFragmentText(item.typeCodeFragment()));
        }

        @Override
        @RequiredUIAccess
        protected void changed() {
            updateSignature();
        }
    }

    private final class PropagateExceptionsAction extends DumbAwareAction implements AnActionWithSyncUpdate {
        private PropagateExceptionsAction() {
            super(RefactoringLocalize.changesignaturePropagateExceptionsTitle(), LocalizeValue.empty(), PlatformIconGroup.nodesExceptionclass());
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            JavaCallerChooser chooser = new JavaCallerChooser(
                myMethod.getMethod(),
                myProject,
                RefactoringLocalize.changesignatureExceptionCallerChooser(),
                myExceptionPropagationRoot,
                callers -> myMethodsToPropagateExceptions = callers
            );
            myExceptionPropagationRoot = chooser.getRoot();
            chooser.showAsync();
        }

        @Override
        public void update(AnActionEvent e) {
            e.getPresentation().setEnabled(!isGenerateDelegate() && mayPropagateExceptions());
        }
    }
}
