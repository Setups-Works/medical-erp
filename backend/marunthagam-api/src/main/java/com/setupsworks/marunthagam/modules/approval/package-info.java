/** Approval workflows (Nitheesh, PLT-19): a second person approves a document above a value before it is acted on. Rules and requests live here; a module that needs an approval calls {@code ApprovalGate}. */
@org.springframework.modulith.ApplicationModule(id = "approval", allowedDependencies = { "audit::api", "notification::api" })
package com.setupsworks.marunthagam.modules.approval;
