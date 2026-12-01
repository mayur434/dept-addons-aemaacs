/**
 * The stages that read content: usage, templates and Experience Fragments. Content is found only through the queries of
 * {@code audit.query}; of a page only its {@code jcr:content} node is read; templates and policies are read from
 * configuration. Every read goes through one place that counts it, slows it down and enforces the limits of the run.
 */
package com.dept.addons.core.audit.content;
