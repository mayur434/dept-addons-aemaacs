/**
 * Every repository query of the audit. Each is answered by a named index and refuses to run any other way
 * ({@code OPTION(TRAVERSAL FAIL)}); values are bound, and the one thing JCR-SQL2 on Oak cannot bind, the folder of
 * {@code ISDESCENDANTNODE}, is written only from a path that passed the shared path rules.
 */
package com.dept.addons.core.audit.query;
