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
package consulo.java.impl.intelliLang.ui;

import com.intellij.java.language.impl.ui.JavaClassEditorBox;
import com.intellij.java.language.psi.PsiClass;
import consulo.configurable.SearchableConfigurable;
import consulo.configurable.SimpleConfigurableByProperties;
import consulo.disposer.Disposable;
import consulo.java.impl.intelliLang.localize.JavaInjectionLocalize;
import consulo.language.editor.ui.EditorBox;
import consulo.language.inject.advanced.Configuration;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import org.jspecify.annotations.Nullable;

/**
 * @author Gregory.Shrago
 */
public class AdvancedInjectionsConfigurable extends SimpleConfigurableByProperties implements SearchableConfigurable {
    private final Project myProject;
    private final Configuration.AdvancedConfiguration myConfiguration;

    public AdvancedInjectionsConfigurable(Project project, Configuration configuration) {
        myProject = project;
        myConfiguration = configuration.getAdvancedConfiguration();
    }

    @RequiredUIAccess
    @Override
    protected Component createLayout(PropertyBuilder propertyBuilder, Disposable uiDisposable) {
        EditorBox languageBox = createAnnotationBox(myConfiguration.getLanguageAnnotationClass());
        propertyBuilder.add(languageBox, myConfiguration::getLanguageAnnotationClass, myConfiguration::setLanguageAnnotation);
        EditorBox patternBox = createAnnotationBox(myConfiguration.getPatternAnnotationClass());
        propertyBuilder.add(patternBox, myConfiguration::getPatternAnnotationClass, myConfiguration::setPatternAnnotation);
        EditorBox substBox = createAnnotationBox(myConfiguration.getSubstAnnotationClass());
        propertyBuilder.add(substBox, myConfiguration::getSubstAnnotationClass, myConfiguration::setSubstAnnotation);

        ComboBox<Configuration.InstrumentationType> instrumentationBox = ComboBox.create(Configuration.InstrumentationType.values());
        instrumentationBox.setTextRenderer(AdvancedInjectionsConfigurable::getName);
        propertyBuilder.add(instrumentationBox, myConfiguration::getInstrumentation, myConfiguration::setInstrumentationType);

        ComboBox<Configuration.DfaOption> dfaBox = ComboBox.create(Configuration.DfaOption.values());
        dfaBox.setTextRenderer(AdvancedInjectionsConfigurable::getName);
        propertyBuilder.add(dfaBox, myConfiguration::getDfaOption, myConfiguration::setDfaOption);

        CheckBox undefinedOperandsBox = CheckBox.create(JavaInjectionLocalize.advancedUndefinedOperands());
        propertyBuilder.add(
            undefinedOperandsBox,
            myConfiguration::isIncludeUncomputablesAsLiterals,
            myConfiguration::setIncludeUncomputablesAsLiterals
        );
        CheckBox sourceModificationBox = CheckBox.create(JavaInjectionLocalize.advancedSourceModification());
        propertyBuilder.add(
            sourceModificationBox,
            myConfiguration::isSourceModificationAllowed,
            myConfiguration::setSourceModificationAllowed
        );

        VerticalLayout root = VerticalLayout.create();
        root.add(LabeledLayout.create(
            JavaInjectionLocalize.advancedGroupAnnotations(),
            FormBuilder.create()
                .addLabeled(JavaInjectionLocalize.advancedAnnotationLanguage(), languageBox)
                .addLabeled(JavaInjectionLocalize.advancedAnnotationPattern(), patternBox)
                .addLabeled(JavaInjectionLocalize.advancedAnnotationSubst(), substBox)
                .build()
        ));

        FormBuilder analysis = FormBuilder.create()
            .addLabeled(JavaInjectionLocalize.advancedInstrumentation(), instrumentationBox)
            .addLabeled(JavaInjectionLocalize.advancedDfa(), dfaBox);
        analysis.addBottom(undefinedOperandsBox);
        analysis.addBottom(sourceModificationBox);
        root.add(LabeledLayout.create(JavaInjectionLocalize.advancedGroupAnalysis(), analysis.build()));
        return root;
    }

    @RequiredUIAccess
    private EditorBox createAnnotationBox(String className) {
        EditorBox box = JavaClassEditorBox.create(
            myProject,
            className,
            JavaInjectionLocalize.dialogTitleChooseAnnotation(),
            PsiClass::isAnnotationType
        );
        box.setEnabled(!myProject.isDefault());
        return box;
    }

    private static LocalizeValue getName(Configuration.@Nullable InstrumentationType type) {
        return switch (type) {
            case NONE -> JavaInjectionLocalize.advancedInstrumentationNone();
            case ASSERT -> JavaInjectionLocalize.advancedInstrumentationAssert();
            case EXCEPTION -> JavaInjectionLocalize.advancedInstrumentationException();
            case null -> LocalizeValue.empty();
        };
    }

    private static LocalizeValue getName(Configuration.@Nullable DfaOption option) {
        return switch (option) {
            case OFF -> JavaInjectionLocalize.advancedDfaOff();
            case RESOLVE -> JavaInjectionLocalize.advancedDfaResolve();
            case ASSIGNMENTS -> JavaInjectionLocalize.advancedDfaAssignments();
            case DFA -> JavaInjectionLocalize.advancedDfaFull();
            case null -> LocalizeValue.empty();
        };
    }

    @Override
    public LocalizeValue getDisplayName() {
        return JavaInjectionLocalize.configurableAdvanced();
    }

    @Override
    public String getHelpTopic() {
        return "reference.settings.injection.advanced";
    }

    @Override
    public String getId() {
        return "IntelliLang.Advanced";
    }
}
