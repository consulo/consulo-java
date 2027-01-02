// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.java.analysis.impl.codeInsight.daemon.impl.analysis;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.annotation.component.ServiceImpl;
import consulo.disposer.Disposable;
import consulo.fileEditor.FileEditor;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.language.editor.DaemonListener;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.psi.event.PsiTreeAnyChangeAbstractAdapter;
import consulo.project.Project;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;

/**
 * Listen for daemon finish events and schedule the on-the-fly optimize imports fix to run in EDT if they are still relevant.
 * This service is needed for batching all these import fix requests in one place to avoid overhead of registering individual Disposables/listeners for each file in {@link PostHighlightingVisitor}
 */
@Singleton
@ServiceAPI(ComponentScope.PROJECT)
@ServiceImpl
public final class OptimizeImportRestarter implements Disposable {
    private final Project myProject;
    private final List<OptimizeRequest> queue = new ArrayList<>(); // guarded by queue
    private final Set<Future<?>> scheduledFutures = ConcurrentHashMap.newKeySet(); // futures of requests for autoimports are stored here to be able to wait for them in tests

    private record OptimizeRequest(PsiFile psiFile, long modificationStampBefore, LocalQuickFix optimizeFix) {
    }

    public static OptimizeImportRestarter getInstance(Project project) {
        return project.getInstance(OptimizeImportRestarter.class);
    }

    @Inject
    OptimizeImportRestarter(Project project) {
        myProject = project;
        myProject.getMessageBus().connect(this).subscribe(DaemonListener.class, new DaemonListener() {
            @Override
            public void daemonFinished(Collection<FileEditor> __) {
                onDaemonFinished();
            }
        });
        PsiManager.getInstance(myProject).addPsiTreeChangeListener(new PsiTreeAnyChangeAbstractAdapter() {
            @Override
            protected void onChange(@Nullable PsiFile __) {
                // something changed, cancel everything because the fix might be invalid, and the highlighting will restart anyway
                clear();
            }
        }, this);
    }

    private void clear() {
        synchronized (queue) {
            drainQueue();
            for (Future<?> future : scheduledFutures) {
                future.cancel(false);
            }
            scheduledFutures.clear();
        }
    }

    private void onDaemonFinished() {
        List<OptimizeRequest> requests = drainQueue();
        for (OptimizeRequest request : requests) {
            if (myProject.isDisposed()) {
                break;
            }
            PsiFile psiFile = request.psiFile();
            if (psiFile.getModificationStamp() != request.modificationStampBefore()) {
                continue;
            }
            if (!psiFile.isWritable()) {
                continue;
            }
            LocalQuickFix optimizeFix = request.optimizeFix();
            if (!DaemonCodeAnalyzer.getInstance(myProject).isErrorAnalyzingFinished(psiFile)) {
                // re-fire when daemon is really finished
                scheduleOnDaemonFinish(psiFile, optimizeFix);
                continue;
            }
            CompletableFuture<?> future = myProject.getUIAccess().giveAsync(() -> {
                if (myProject.isDisposed() || !psiFile.isValid() || psiFile.getModificationStamp() != request.modificationStampBefore()) {
                    return;
                }
                ProblemDescriptor descriptor = IntentionContext.of(myProject, null, psiFile).createDescriptor(optimizeFix);
                if (optimizeFix.isAvailable(descriptor)) {
                    optimizeFix.applyFix(myProject, descriptor);
                }
            });
            scheduledFutures.add(future);
            future.whenComplete((__, ___) -> scheduledFutures.remove(future));
        }
    }

    private List<OptimizeRequest> drainQueue() {
        synchronized (queue) {
            List<OptimizeRequest> requests = new ArrayList<>(queue);
            queue.clear();
            return requests;
        }
    }

    void scheduleOnDaemonFinish(PsiFile psiFile, LocalQuickFix optimizeFix) {
        long modificationStampBefore = psiFile.getModificationStamp();
        synchronized (queue) {
            queue.add(new OptimizeRequest(psiFile, modificationStampBefore, optimizeFix));
        }
    }

    public void waitForScheduledOptimizeImportRequestsInTests() throws ExecutionException, InterruptedException {
        for (Future<?> future : scheduledFutures) {
            future.get();
        }
    }

    @Override
    public void dispose() {
        clear();
    }
}
