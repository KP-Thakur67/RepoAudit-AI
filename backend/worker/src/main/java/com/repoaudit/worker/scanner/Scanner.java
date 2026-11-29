package com.repoaudit.worker.scanner;

import com.repoaudit.shared.entity.Scan;
import com.repoaudit.worker.sandbox.SandboxWorkspace;

public interface Scanner {

    String getName();

    ScannerResult scan(SandboxWorkspace workspace, Scan scan);
}