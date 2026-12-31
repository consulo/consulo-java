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
package com.intellij.java.impl.javadoc;

import com.intellij.java.language.psi.PsiKeyword;
import consulo.configurable.Configurable;
import consulo.disposer.Disposable;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.TextBox;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.io.File;

public final class JavadocConfigurable implements Configurable {
    private @Nullable JavadocGenerationAdditionalUi myPanel;
    private final JavadocConfiguration myConfiguration;

    public JavadocConfigurable(JavadocConfiguration configuration) {
        myConfiguration = configuration;
    }

    @RequiredUIAccess
    public Component createUIComponent(Disposable parentDisposable) {
        myPanel = new JavadocGenerationAdditionalUi(parentDisposable);
        return myPanel.getComponent();
    }

    @RequiredUIAccess
    public void applyTo(JavadocConfiguration configuration) {
        configuration.setOutputDirectory(toSystemIndependentFormat(myPanel.myTfOutputDir.getValue()));
        configuration.setOtherOptions(convertString(myPanel.myOtherOptionsField.getValue()));
        configuration.setHeapSize(convertString(myPanel.myHeapSizeField.getValue()));
        configuration.setLocale(convertString(myPanel.myLocaleTextField.getValue()));
        configuration.setOpenInBrowser(myPanel.myOpenInBrowserCheckBox.getValueOrError());
        configuration.setScope(convertString(myPanel.getScope()));
        configuration.setHierarchy(myPanel.myHierarchy.getValueOrError());
        configuration.setNavigator(myPanel.myNavigator.getValueOrError());
        configuration.setIndex(myPanel.myIndex.getValueOrError());
        configuration.setSeparateIndex(myPanel.mySeparateIndex.getValueOrError());
        configuration.setDocumentTagUse(myPanel.myTagUse.getValueOrError());
        configuration.setDocumentTagAuthor(myPanel.myTagAuthor.getValueOrError());
        configuration.setDocumentTagVersion(myPanel.myTagVersion.getValueOrError());
        configuration.setDocumentTagDeprecated(myPanel.myTagDeprecated.getValueOrError());
        configuration.setDeprecatedList(myPanel.myDeprecatedList.getValueOrError());
        configuration.setIncludeLibs(myPanel.myIncludeLibraryCb.getValueOrError());
    }

    @RequiredUIAccess
    public void loadFrom(JavadocConfiguration configuration) {
        myPanel.myTfOutputDir.setValue(toUserSystemFormat(configuration.getOutputDirectory()));
        myPanel.myOtherOptionsField.setValue(configuration.getOtherOptions());
        myPanel.myHeapSizeField.setValue(configuration.getHeapSize());
        myPanel.myLocaleTextField.setValue(configuration.getLocale());
        myPanel.myOpenInBrowserCheckBox.setValue(configuration.isOpenInBrowser());
        myPanel.setScope(configuration.getScope());
        myPanel.myHierarchy.setValue(configuration.isHierarchy());
        myPanel.myNavigator.setValue(configuration.isNavigator());
        myPanel.myIndex.setValue(configuration.isIndex());
        myPanel.mySeparateIndex.setValue(configuration.isSeparateIndex());
        myPanel.myTagUse.setValue(configuration.isDocumentTagUse());
        myPanel.myTagAuthor.setValue(configuration.isDocumentTagAuthor());
        myPanel.myTagVersion.setValue(configuration.isDocumentTagVersion());
        myPanel.myTagDeprecated.setValue(configuration.isDocumentTagDeprecated());
        myPanel.myDeprecatedList.setValue(configuration.isDeprecatedList());

        myPanel.myIncludeLibraryCb.setValue(configuration.isIncludeLibs());
    }

    @RequiredUIAccess
    public boolean isModified() {
        boolean isModified;

        JavadocConfiguration configuration = myConfiguration;
        isModified = !compareStrings(myPanel.myTfOutputDir.getValue(), toUserSystemFormat(configuration.getOutputDirectory()));
        isModified |= !compareStrings(myPanel.myOtherOptionsField.getValue(), configuration.getOtherOptions());
        isModified |= !compareStrings(myPanel.myHeapSizeField.getValue(), configuration.getHeapSize());
        isModified |= myPanel.myOpenInBrowserCheckBox.getValueOrError() != configuration.isOpenInBrowser();
        isModified |= !compareStrings(myPanel.getScope(), (configuration.getScope() == null ? PsiKeyword.PROTECTED : configuration.getScope()));
        isModified |= myPanel.myHierarchy.getValueOrError() != configuration.isHierarchy();
        isModified |= myPanel.myNavigator.getValueOrError() != configuration.isNavigator();
        isModified |= myPanel.myIndex.getValueOrError() != configuration.isIndex();
        isModified |= myPanel.mySeparateIndex.getValueOrError() != configuration.isSeparateIndex();
        isModified |= myPanel.myTagUse.getValueOrError() != configuration.isDocumentTagUse();
        isModified |= myPanel.myTagAuthor.getValueOrError() != configuration.isDocumentTagAuthor();
        isModified |= myPanel.myTagVersion.getValueOrError() != configuration.isDocumentTagVersion();
        isModified |= myPanel.myTagDeprecated.getValueOrError() != configuration.isDocumentTagDeprecated();
        isModified |= myPanel.myDeprecatedList.getValueOrError() != configuration.isDeprecatedList();
        isModified |= myPanel.myIncludeLibraryCb.getValueOrError() != configuration.isIncludeLibs();

        return isModified;
    }

    @RequiredUIAccess
    public final void apply() {
        applyTo(myConfiguration);
    }

    @RequiredUIAccess
    public void reset() {
        loadFrom(myConfiguration);
    }

    private static boolean compareStrings(@Nullable String string1, @Nullable String string2) {
        if (string1 == null) {
            string1 = "";
        }
        if (string2 == null) {
            string2 = "";
        }
        return string1.equals(string2);
    }

    @RequiredUIAccess
    public void disposeUIResources() {
        myPanel = null;
    }

    private static @Nullable String convertString(@Nullable String s) {
        if (s != null && s.trim().length() == 0) {
            return null;
        }
        return s;
    }

    private static @Nullable String toSystemIndependentFormat(String directory) {
        if (directory.length() == 0) {
            return null;
        }
        return directory.replace(File.separatorChar, '/');
    }

    private static String toUserSystemFormat(@Nullable String directory) {
        if (directory == null) {
            return "";
        }
        return directory.replace('/', File.separatorChar);
    }

    @Override
    public LocalizeValue getDisplayName() {
        return LocalizeValue.empty();
    }

    public String getHelpTopic() {
        return "project.propJavaDoc";
    }

    @RequiredUIAccess
    public String getOutputDir() {
        return myPanel.myTfOutputDir.getValue();
    }

    public TextBox getOutputDirField() {
        return myPanel.myTfOutputDir.getComponent();
    }
}
