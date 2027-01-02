// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package com.intellij.java.impl.codeInspection.dataFlow;

import com.intellij.java.analysis.impl.codeInsight.DefaultInferredAnnotationProvider;
import com.intellij.java.analysis.impl.codeInsight.intention.AddAnnotationPsiFix;
import com.intellij.java.analysis.impl.codeInspection.dataFlow.ContractInspection;
import com.intellij.java.analysis.impl.codeInspection.dataFlow.JavaMethodContractUtil;
import com.intellij.java.analysis.impl.codeInspection.dataFlow.MutationSignature;
import com.intellij.java.analysis.impl.codeInspection.dataFlow.StandardMethodContract;
import com.intellij.java.impl.codeInsight.ExternalAnnotationsManagerImpl;
import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.codeInsight.AnnotationUtil;
import com.intellij.java.language.codeInsight.ExternalAnnotationsManager;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.PsiAnnotation;
import com.intellij.java.language.psi.PsiMethod;
import com.intellij.java.language.psi.PsiModifierListOwner;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.codeEditor.Editor;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.Language;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.intention.LowPriorityAction;
import consulo.language.editor.intention.SingleFixIntentionTool;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awt.*;
import consulo.ui.ex.awt.event.DocumentAdapter;
import consulo.util.lang.StringUtil;
import org.jetbrains.annotations.Contract;
import org.jspecify.annotations.Nullable;

import java.awt.*;
import java.util.Collections;
import java.util.List;
import javax.swing.*;
import javax.swing.event.DocumentEvent;

/**
 * @author peter
 */
@ExtensionImpl
public class EditContractIntention extends SingleFixIntentionTool implements LowPriorityAction {
    private static final String ourPrompt = "<html>Please specify the contract text<p>" +
        "Example: <code>_, null -> false</code><br>" +
        "<small>See intention action description for more details</small></html>";

    @Override
    public String getId() {
        return "id.EditContractIntention";
    }

    @Override
    public Language getLanguage() {
        return JavaLanguage.INSTANCE;
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupAnnotations()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.editContractDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.editContractBefore(),
            JavaIntentionLocalize.editContractAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return LocalizeValue.localizeTODO("Edit method contract");
    }

    @Nullable
    @RequiredReadAction
    private static PsiMethod getTargetMethod(Editor editor, PsiFile file) {
        PsiModifierListOwner owner = AddAnnotationPsiFix.getContainer(file, editor.getCaretModel().getOffset(), true);
        if (owner instanceof PsiMethod ownerMethod && ExternalAnnotationsManagerImpl.areExternalAnnotationsApplicable(owner)) {
            return owner.getOriginalElement() instanceof PsiMethod originalMethod ? originalMethod : ownerMethod;
        }
        return null;
    }

    @Override
    @RequiredReadAction
    protected @Nullable LocalizeValue getFixName(IntentionContext context) {
        Editor editor = context.editor();
        PsiFile file = context.file();
        PsiMethod method = getTargetMethod(editor, file);
        if (method != null) {
            boolean hasContract = JavaMethodContractUtil.findContractAnnotation(method) != null;
            return LocalizeValue.localizeTODO(
                hasContract ? "Edit method contract of '" + method.getName() + "'" : "Add method contract to '" + method.getName() + "'"
            );
        }
        return null;
    }

    @Override
    @RequiredUIAccess
    protected void applyFix(IntentionContext context) {
        Project project = context.project();
        Editor editor = context.editor();
        PsiFile file = context.file();
        final PsiMethod method = getTargetMethod(editor, file);
        assert method != null;
        PsiAnnotation existingAnno = AnnotationUtil.findAnnotationInHierarchy(method, Collections.singleton(Contract.class.getName()));
        String oldContract = existingAnno == null ? null : AnnotationUtil.getStringAttributeValue(existingAnno, "value");
        boolean oldPure = existingAnno != null && Boolean.TRUE.equals(AnnotationUtil.getBooleanAttributeValue(existingAnno, "pure"));
        String oldMutates = existingAnno == null ? null : AnnotationUtil.getStringAttributeValue(existingAnno, "mutates");

        JBTextField contractText = new JBTextField(oldContract);
        JBTextField mutatesText = new JBTextField(oldMutates);
        JCheckBox pureCB = createPureCheckBox(oldPure);
        DialogBuilder builder = createDialog(project, contractText, pureCB, mutatesText);
        DocumentAdapter validator = new DocumentAdapter() {
            @Override
            protected void textChanged(DocumentEvent e) {
                String contractError = getContractErrorMessage(contractText.getText(), method);
                if (contractError != null) {
                    builder.setOkActionEnabled(false);
                    builder.setErrorText(contractError, contractText);
                }
                else {
                    LocalizeValue mutatesError = getMutatesErrorMessage(mutatesText.getText(), method);
                    if (mutatesError.isNotEmpty()) {
                        builder.setOkActionEnabled(false);
                        builder.setErrorText(mutatesError.get(), mutatesText);
                    }
                    else {
                        builder.setOkActionEnabled(true);
                        builder.setErrorText(null);
                    }
                }
            }
        };
        Runnable updateControls = () -> {
            if (pureCB.isSelected()) {
                mutatesText.setText("");
                mutatesText.setEnabled(false);
            }
            else {
                mutatesText.setEnabled(true);
            }
        };
        pureCB.addChangeListener(e -> updateControls.run());
        contractText.getDocument().addDocumentListener(validator);
        mutatesText.getDocument().addDocumentListener(validator);
        updateControls.run();
        if (builder.showAndGet()) {
            updateContract(method, contractText.getText(), pureCB.isSelected(), mutatesText.getText());
        }
    }

    private static DialogBuilder createDialog(
        Project project,
        JBTextField contractText,
        JCheckBox pureCB,
        JBTextField mutatesText
    ) {
        JPanel panel = new JPanel(new GridBagLayout());

        GridBagConstraints constraints =
            new GridBagConstraints(0, 0, 2, 1, 4.0, 1.0, GridBagConstraints.WEST, GridBagConstraints.HORIZONTAL, JBUI.insets(2), 0, 0);
        panel.add(Messages.configureMessagePaneUi(new JTextPane(), ourPrompt), constraints);
        constraints.gridx = 0;
        constraints.gridy = 1;
        constraints.gridwidth = 1;
        constraints.weightx = 1;
        JLabel contractLabel = new JLabel("Contract:");
        contractLabel.setDisplayedMnemonic('c');
        contractLabel.setLabelFor(contractText);
        panel.add(contractLabel, constraints);
        constraints.gridx = 1;
        constraints.weightx = 3;
        panel.add(contractText, constraints);
        constraints.gridx = 0;
        constraints.gridy = 2;
        constraints.gridwidth = 2;
        constraints.weightx = 4;
        panel.add(pureCB, constraints);
        panel.add(pureCB, constraints);
        if (project.getApplication().isInternal()) {
            constraints.gridx = 0;
            constraints.gridy = 3;
            constraints.weightx = 1;
            constraints.gridwidth = 1;
            JLabel mutatesLabel = new JLabel("Mutates:");
            mutatesLabel.setDisplayedMnemonic('m');
            mutatesLabel.setLabelFor(mutatesText);
            panel.add(mutatesLabel, constraints);
            constraints.gridx = 1;
            constraints.weightx = 3;
            panel.add(mutatesText, constraints);
        }

        DialogBuilder builder = new DialogBuilder(project).setNorthPanel(panel).title("Edit Method Contract");
        builder.setPreferredFocusComponent(contractText);
        builder.setHelpId("define_contract_dialog");
        return builder;
    }

    private static JCheckBox createPureCheckBox(boolean selected) {
        JCheckBox pureCB = new NonFocusableCheckBox("Method is pure (has no side effects)");
        pureCB.setMnemonic('p');
        pureCB.setSelected(selected);
        return pureCB;
    }

    private static void updateContract(PsiMethod method, String contract, boolean pure, String mutates) {
        Project project = method.getProject();
        ExternalAnnotationsManager manager = ExternalAnnotationsManager.getInstance(project);
        manager.deannotate(method, JavaMethodContractUtil.ORG_JETBRAINS_ANNOTATIONS_CONTRACT);
        PsiAnnotation mockAnno = DefaultInferredAnnotationProvider.createContractAnnotation(project, pure, contract, mutates);
        if (mockAnno != null) {
            try {
                manager.annotateExternally(
                    method,
                    JavaMethodContractUtil.ORG_JETBRAINS_ANNOTATIONS_CONTRACT,
                    method.getContainingFile(),
                    mockAnno.getParameterList().getAttributes()
                );
            }
            catch (ExternalAnnotationsManager.CanceledConfigurationException ignored) {
            }
        }
        DaemonCodeAnalyzer.getInstance(project).restart();
    }

    private static LocalizeValue getMutatesErrorMessage(String mutates, PsiMethod method) {
        if (StringUtil.isEmpty(mutates)) {
            return LocalizeValue.empty();
        }
        String error = MutationSignature.checkSignature(mutates, method);
        return error == null ? LocalizeValue.empty() : LocalizeValue.of(error);
    }

    @Nullable
    private static String getContractErrorMessage(String contract, PsiMethod method) {
        if (StringUtil.isEmpty(contract)) {
            return null;
        }
        StandardMethodContract.ParseException error = ContractInspection.checkContract(method, contract);
        return error != null ? error.getMessage() : null;
    }

    @Override
    public boolean startInWriteAction() {
        return false;
    }
}
