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
import consulo.ui.ex.awtUnsafe.TargetAWT;

import javax.swing.*;
import java.io.File;

public final class JavadocConfigurable implements Configurable {
    private JavadocGenerationPanel myPanel;
    private final JavadocConfiguration myConfiguration;

    public JavadocConfigurable(JavadocConfiguration configuration) {
        myConfiguration = configuration;
    }

    public Component createUIComponent(Disposable parentDisposable) {
        myPanel = new JavadocGenerationPanel();
        return TargetAWT.wrap(myPanel.myPanel);
    }

    public void applyTo(JavadocConfiguration configuration) {
        configuration.setOutputDirectory(toSystemIndependentFormat(myPanel.myTfOutputDir.getText()));
        configuration.setOtherOptions(convertString(myPanel.myOtherOptionsField.getText()));
        configuration.setHeapSize(convertString(myPanel.myHeapSizeField.getText()));
        configuration.setLocale(convertString(myPanel.myLocaleTextField.getText()));
        configuration.setOpenInBrowser(myPanel.myOpenInBrowserCheckBox.isSelected());
        configuration.setScope(convertString(myPanel.getScope()));
        configuration.setHierarchy(myPanel.myHierarchy.isSelected());
        configuration.setNavigator(myPanel.myNavigator.isSelected());
        configuration.setIndex(myPanel.myIndex.isSelected());
        configuration.setSeparateIndex(myPanel.mySeparateIndex.isSelected());
        configuration.setDocumentTagUse(myPanel.myTagUse.isSelected());
        configuration.setDocumentTagAuthor(myPanel.myTagAuthor.isSelected());
        configuration.setDocumentTagVersion(myPanel.myTagVersion.isSelected());
        configuration.setDocumentTagDeprecated(myPanel.myTagDeprecated.isSelected());
        configuration.setDeprecatedList(myPanel.myDeprecatedList.isSelected());
        configuration.setIncludeLibs(myPanel.myIncludeLibraryCb.isSelected());
    }

    public void loadFrom(JavadocConfiguration configuration) {
        myPanel.myTfOutputDir.setText(toUserSystemFormat(configuration.getOutputDirectory()));
        myPanel.myOtherOptionsField.setText(configuration.getOtherOptions());
        myPanel.myHeapSizeField.setText(configuration.getHeapSize());
        myPanel.myLocaleTextField.setText(configuration.getLocale());
        myPanel.myOpenInBrowserCheckBox.setSelected(configuration.isOpenInBrowser());
        myPanel.setScope(configuration.getScope());
        myPanel.myHierarchy.setSelected(configuration.isHierarchy());
        myPanel.myNavigator.setSelected(configuration.isNavigator());
        myPanel.myIndex.setSelected(configuration.isIndex());
        myPanel.mySeparateIndex.setSelected(configuration.isSeparateIndex());
        myPanel.myTagUse.setSelected(configuration.isDocumentTagUse());
        myPanel.myTagAuthor.setSelected(configuration.isDocumentTagAuthor());
        myPanel.myTagVersion.setSelected(configuration.isDocumentTagVersion());
        myPanel.myTagDeprecated.setSelected(configuration.isDocumentTagDeprecated());
        myPanel.myDeprecatedList.setSelected(configuration.isDeprecatedList());

        myPanel.mySeparateIndex.setEnabled(myPanel.myIndex.isSelected());
        myPanel.myDeprecatedList.setEnabled(myPanel.myTagDeprecated.isSelected());

        myPanel.myIncludeLibraryCb.setSelected(configuration.isIncludeLibs());
    }

    public boolean isModified() {
        boolean isModified;

        JavadocConfiguration configuration = myConfiguration;
        isModified = !compareStrings(myPanel.myTfOutputDir.getText(), toUserSystemFormat(configuration.getOutputDirectory()));
        isModified |= !compareStrings(myPanel.myOtherOptionsField.getText(), configuration.getOtherOptions());
        isModified |= !compareStrings(myPanel.myHeapSizeField.getText(), configuration.getHeapSize());
        isModified |= myPanel.myOpenInBrowserCheckBox.isSelected() != configuration.isOpenInBrowser();
        isModified |= !compareStrings(myPanel.getScope(), (configuration.getScope() == null ? PsiKeyword.PROTECTED : configuration.getScope()));
        isModified |= myPanel.myHierarchy.isSelected() != configuration.isHierarchy();
        isModified |= myPanel.myNavigator.isSelected() != configuration.isNavigator();
        isModified |= myPanel.myIndex.isSelected() != configuration.isIndex();
        isModified |= myPanel.mySeparateIndex.isSelected() != configuration.isSeparateIndex();
        isModified |= myPanel.myTagUse.isSelected() != configuration.isDocumentTagUse();
        isModified |= myPanel.myTagAuthor.isSelected() != configuration.isDocumentTagAuthor();
        isModified |= myPanel.myTagVersion.isSelected() != configuration.isDocumentTagVersion();
        isModified |= myPanel.myTagDeprecated.isSelected() != configuration.isDocumentTagDeprecated();
        isModified |= myPanel.myDeprecatedList.isSelected() != configuration.isDeprecatedList();
        isModified |= myPanel.myIncludeLibraryCb.isSelected() != configuration.isIncludeLibs();

        return isModified;
    }

    public final void apply() {
        applyTo(myConfiguration);
    }

    public void reset() {
        loadFrom(myConfiguration);
    }

    private static boolean compareStrings(String string1, String string2) {
        if (string1 == null) {
            string1 = "";
        }
        if (string2 == null) {
            string2 = "";
        }
        return string1.equals(string2);
    }

    public void disposeUIResources() {
        myPanel = null;
    }

    private static String convertString(String s) {
        if (s != null && s.trim().length() == 0) {
            return null;
        }
        return s;
    }

    private static String toSystemIndependentFormat(String directory) {
        if (directory.length() == 0) {
            return null;
        }
        return directory.replace(File.separatorChar, '/');
    }

    private static String toUserSystemFormat(String directory) {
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

    public String getOutputDir() {
        return myPanel.myTfOutputDir.getText();
    }

    public JTextField getOutputDirField() {
        return myPanel.myTfOutputDir.getTextField();
    }
}
