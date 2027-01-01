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
package com.intellij.java.impl.slicer;

import consulo.annotation.access.RequiredReadAction;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.project.Project;
import consulo.ui.TextAttribute;
import consulo.ui.ex.tree.PresentationData;
import consulo.usage.TextChunk;
import consulo.usage.Usage;
import consulo.usage.UsageInfo2UsageAdapter;
import consulo.usage.util.ChunkExtractor;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * @author cdr
 */
public class SliceLeafValueRootNode extends SliceNode {
  protected final List<SliceNode> myCachedChildren;

  public SliceLeafValueRootNode(Project project,
                                PsiElement leafExpression,
                                SliceNode root,
                                List<SliceNode> children,
                                SliceAnalysisParams params) {
    super(project, SliceUsage.createRootUsage(leafExpression, params), root.targetEqualUsages);
    myCachedChildren = children;
  }

  @Override
  public Collection<SliceNode> getChildren() {
    return myCachedChildren;
  }

  @Override
  protected void update(PresentationData presentation) {
  }

  @Override
  public String toString() {
    Usage myLeafExpression = getValue();
    String text;
    if (myLeafExpression instanceof UsageInfo2UsageAdapter) {
      PsiElement element = ((UsageInfo2UsageAdapter) myLeafExpression).getUsageInfo().getElement();
      text = element == null ? "" : element.getText();
    } else {
      text = "Other";
    }
    return "Value: " + text;
  }

  @Override
  @RequiredReadAction
  protected void fillText(SliceNodeText text) {
    text.append("Value: ", TextAttribute.REGULAR);

    PsiElement element = getValue().getElement();
    if (element == null) {
      text.appendInvalid();
      return;
    }

    PsiFile file = element.getContainingFile();
    List<TextChunk> chunks = new ArrayList<>();
    ChunkExtractor.getExtractor(file).createTextChunks(
      getValue(),
      file.getText(),
      element.getTextRange().getStartOffset(),
      element.getTextRange().getEndOffset(),
      false,
      chunks
    );
    for (TextChunk chunk : chunks) {
      text.appendChunk(chunk);
    }
  }
}
