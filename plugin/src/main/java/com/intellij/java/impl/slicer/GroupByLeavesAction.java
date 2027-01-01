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
import consulo.application.AllIcons;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithAsyncUpdate;
import consulo.ui.ex.action.coroutine.ActionSafeReadLock;
import consulo.util.concurrent.coroutine.Coroutine;

/**
 * @author cdr
 */
class GroupByLeavesAction extends AnAction implements AnActionWithAsyncUpdate {
  private final SliceTreeBuilder myTreeBuilder;
  private static final String TEXT = "Group by leaf expression";

  public GroupByLeavesAction(SliceTreeBuilder treeBuilder) {
    super(TEXT, "Show original expression values that might appear in this place", AllIcons.Nodes.Tag);
    myTreeBuilder = treeBuilder;
  }

  @Override
  public Coroutine<?, ?> updateAsync(AnActionEvent e) {
    return ActionSafeReadLock.run(
      e,
      presentation -> presentation.setText(TEXT + (myTreeBuilder.analysisInProgress ? " (Analysis in progress)" : "")),
      presentation -> presentation.setEnabled(isAvailable())
    ).toCoroutine();
  }

  @RequiredReadAction
  private boolean isAvailable() {
    return !myTreeBuilder.analysisInProgress && !myTreeBuilder.splitByLeafExpressions;
  }

  @Override
  @RequiredUIAccess
  public void actionPerformed(AnActionEvent e) {
    myTreeBuilder.switchToGroupedByLeavesNodes();
  }
}
