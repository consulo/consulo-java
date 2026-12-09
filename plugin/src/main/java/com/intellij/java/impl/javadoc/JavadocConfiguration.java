/*
 * Copyright 2000-2016 JetBrains s.r.o.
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

import com.dslplatform.json.CompiledJson;
import com.intellij.java.language.psi.PsiKeyword;
import consulo.util.xml.serializer.annotation.OptionTag;
import org.jspecify.annotations.Nullable;

/**
 * The option names of the XML form are the ones the settings had in {@code misc.xml}, so they are still read from there.
 *
 * @author Eugene Zhuravlev
 * @since Apr 24, 2004
 */
@CompiledJson
public class JavadocConfiguration {
    private @Nullable String myOutputDirectory;
    private @Nullable String myScope = PsiKeyword.PROTECTED;
    private boolean myHierarchy = true;
    private boolean myNavigator = true;
    private boolean myIndex = true;
    private boolean mySeparateIndex = true;
    private boolean myDocumentTagUse;
    private boolean myDocumentTagAuthor;
    private boolean myDocumentTagVersion;
    private boolean myDocumentTagDeprecated = true;
    private boolean myDeprecatedList = true;
    private @Nullable String myOtherOptions = "";
    private @Nullable String myHeapSize;
    private @Nullable String myLocale;
    private boolean myOpenInBrowser = true;
    private boolean myIncludeLibs;
    private boolean myLinkToJdkDocs;

    @OptionTag("OUTPUT_DIRECTORY")
    public @Nullable String getOutputDirectory() {
        return myOutputDirectory;
    }

    public void setOutputDirectory(@Nullable String outputDirectory) {
        myOutputDirectory = outputDirectory;
    }

    @OptionTag("OPTION_SCOPE")
    public @Nullable String getScope() {
        return myScope;
    }

    public void setScope(@Nullable String scope) {
        myScope = scope;
    }

    @OptionTag("OPTION_HIERARCHY")
    public boolean isHierarchy() {
        return myHierarchy;
    }

    public void setHierarchy(boolean hierarchy) {
        myHierarchy = hierarchy;
    }

    @OptionTag("OPTION_NAVIGATOR")
    public boolean isNavigator() {
        return myNavigator;
    }

    public void setNavigator(boolean navigator) {
        myNavigator = navigator;
    }

    @OptionTag("OPTION_INDEX")
    public boolean isIndex() {
        return myIndex;
    }

    public void setIndex(boolean index) {
        myIndex = index;
    }

    @OptionTag("OPTION_SEPARATE_INDEX")
    public boolean isSeparateIndex() {
        return mySeparateIndex;
    }

    public void setSeparateIndex(boolean separateIndex) {
        mySeparateIndex = separateIndex;
    }

    @OptionTag("OPTION_DOCUMENT_TAG_USE")
    public boolean isDocumentTagUse() {
        return myDocumentTagUse;
    }

    public void setDocumentTagUse(boolean documentTagUse) {
        myDocumentTagUse = documentTagUse;
    }

    @OptionTag("OPTION_DOCUMENT_TAG_AUTHOR")
    public boolean isDocumentTagAuthor() {
        return myDocumentTagAuthor;
    }

    public void setDocumentTagAuthor(boolean documentTagAuthor) {
        myDocumentTagAuthor = documentTagAuthor;
    }

    @OptionTag("OPTION_DOCUMENT_TAG_VERSION")
    public boolean isDocumentTagVersion() {
        return myDocumentTagVersion;
    }

    public void setDocumentTagVersion(boolean documentTagVersion) {
        myDocumentTagVersion = documentTagVersion;
    }

    @OptionTag("OPTION_DOCUMENT_TAG_DEPRECATED")
    public boolean isDocumentTagDeprecated() {
        return myDocumentTagDeprecated;
    }

    public void setDocumentTagDeprecated(boolean documentTagDeprecated) {
        myDocumentTagDeprecated = documentTagDeprecated;
    }

    @OptionTag("OPTION_DEPRECATED_LIST")
    public boolean isDeprecatedList() {
        return myDeprecatedList;
    }

    public void setDeprecatedList(boolean deprecatedList) {
        myDeprecatedList = deprecatedList;
    }

    @OptionTag("OTHER_OPTIONS")
    public @Nullable String getOtherOptions() {
        return myOtherOptions;
    }

    public void setOtherOptions(@Nullable String otherOptions) {
        myOtherOptions = otherOptions;
    }

    @OptionTag("HEAP_SIZE")
    public @Nullable String getHeapSize() {
        return myHeapSize;
    }

    public void setHeapSize(@Nullable String heapSize) {
        myHeapSize = heapSize;
    }

    @OptionTag("LOCALE")
    public @Nullable String getLocale() {
        return myLocale;
    }

    public void setLocale(@Nullable String locale) {
        myLocale = locale;
    }

    @OptionTag("OPEN_IN_BROWSER")
    public boolean isOpenInBrowser() {
        return myOpenInBrowser;
    }

    public void setOpenInBrowser(boolean openInBrowser) {
        myOpenInBrowser = openInBrowser;
    }

    @OptionTag("OPTION_INCLUDE_LIBS")
    public boolean isIncludeLibs() {
        return myIncludeLibs;
    }

    public void setIncludeLibs(boolean includeLibs) {
        myIncludeLibs = includeLibs;
    }

    @OptionTag("OPTION_LINK_TO_JDK_DOCS")
    public boolean isLinkToJdkDocs() {
        return myLinkToJdkDocs;
    }

    public void setLinkToJdkDocs(boolean linkToJdkDocs) {
        myLinkToJdkDocs = linkToJdkDocs;
    }
}
