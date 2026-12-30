// Copyright 2026 Goldman Sachs
// ©2026 JP Morgan Chase & Co. All rights reserved.
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package org.finos.legend.pure.specification.generation;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Persistent assignment of FlatBuffer table-field IDs across builds, so the
 * binary wire format stays compatible regardless of how the upstream RDF
 * iteration orders M3 properties.
 *
 * <p>FlatBuffer's {@code (id: N)} attribute pins a field's vtable offset to
 * {@code N} regardless of declaration order. Without persistent IDs, every
 * {@code RdfFbsSchemaGenerator} run could emit {@code m3.fbs} with fields in
 * a different order (Apache Jena's {@code ResIterator} doesn't guarantee
 * iteration order), and the resulting {@code flatc}-generated Java classes
 * would have different vtable offsets — pdbs written with one build couldn't
 * be read by another. Pinning IDs once and reusing them across builds is
 * the wire-stable solution, the same pattern protobuf field numbers use.</p>
 *
 * <h2>File format</h2>
 * <pre>
 *   # comments and blank lines are ignored
 *   ClassDef.classifier_generic_type=0
 *   ClassDef.source_information=1
 *   ClassDef.properties=2
 *   ...
 *   PropertyDef.name=0
 *   ...
 * </pre>
 *
 * <h2>Append-only invariant</h2>
 * <p>Existing entries are never reused or removed. When the schema gains a
 * new property, {@link #idFor} assigns the next-unused-ID for that table
 * (max-existing + 1) and persists it. Removed properties leave their slot
 * intact; the FBS emitter renders them as {@code (deprecated)} so the
 * vtable shape doesn't change. PR review on this file = review on schema
 * evolution: any unexpected addition or removal is visible in the diff.</p>
 *
 * <h2>Concurrency</h2>
 * <p>Single-threaded. The schema generator runs synchronously in the
 * {@code m3.fbs} generation, so no synchronisation is
 * needed.</p>
 */
public final class FbsFieldIdRegistry
{
    /**
     * tableName → (fieldName → id). Outer map kept TreeMap for stable
     * file ordering (alphabetical by table); inner kept LinkedHashMap so
     * existing insertion order survives round-trip writes (load preserves
     * the file's order, save replays it).
     */
    private final TreeMap<String, LinkedHashMap<String, Integer>> ids = new TreeMap<>();

    private final Path path;
    private boolean dirty;

    /** Load the registry from {@code path}. Missing file → empty registry. */
    public static FbsFieldIdRegistry load(Path path) throws IOException
    {
        FbsFieldIdRegistry r = new FbsFieldIdRegistry(path);
        if (!Files.isRegularFile(path))
        {
            return r;
        }
        for (String line : Files.readAllLines(path, StandardCharsets.UTF_8))
        {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#"))
            {
                continue;
            }
            int eq = trimmed.indexOf('=');
            int dot = trimmed.indexOf('.');
            if (eq < 0 || dot < 0 || dot >= eq)
            {
                throw new IOException("Malformed line in " + path + ": " + line);
            }
            String table = trimmed.substring(0, dot);
            String field = trimmed.substring(dot + 1, eq);
            int id = Integer.parseInt(trimmed.substring(eq + 1).trim());
            r.ids.computeIfAbsent(table, k -> new LinkedHashMap<>()).put(field, id);
        }
        return r;
    }

    private FbsFieldIdRegistry(Path path)
    {
        this.path = path;
    }

    /**
     * Return the persistent ID for {@code (table, field)}, assigning a fresh
     * one on first sight. {@code isUnion} reserves an extra slot for
     * FlatBuffer's implicit {@code <field>_type} byte (which lives at the
     * union's id minus one); without that reservation, flatc rejects the
     * schema with "union must be on second field" because it needs id ≥ 1.
     * The slot is in the registry too, so that every number has its line.
     */
    public int idFor(String table, String field, boolean isUnion)
    {
        LinkedHashMap<String, Integer> tableIds = ids.computeIfAbsent(table, k -> {
            dirty = true;
            return new LinkedHashMap<>();
        });
        Integer existing = tableIds.get(field);
        if (existing != null)
        {
            if (isUnion)
            {
                lockTypeOfUnion(table, tableIds, field, existing);
            }
            return existing;
        }
        int max = tableIds.values().stream().mapToInt(Integer::intValue).max().orElse(-1);
        // Scalar: max + 1. Union: max + 2 — slot max+1 is the implicit
        // <field>_type byte; the union itself sits at max+2.
        int next = isUnion ? max + 2 : max + 1;
        if (isUnion)
        {
            lockTypeOfUnion(table, tableIds, field, next);
        }
        tableIds.put(field, next);
        dirty = true;
        return next;
    }

    /** The name FlatBuffers gives the field which holds the type of a union. */
    static String typeOfUnion(String field)
    {
        return field + "_type";
    }

    /** A field that became a union keeps the id it had, and the one before, for its type, may be another field's. */
    private void lockTypeOfUnion(String table, LinkedHashMap<String, Integer> tableIds, String field, int id)
    {
        String type = typeOfUnion(field);
        for (Map.Entry<String, Integer> e : tableIds.entrySet())
        {
            if (e.getValue() == id - 1 && !e.getKey().equals(type))
            {
                throw new IllegalStateException("FBS field ids: " + table + "." + field + " is a union at id " + id
                        + ", whose type takes id " + (id - 1) + ", already " + table + "." + e.getKey()
                        + "'s: renumber " + table + " in m3-fbs-field-ids.txt (a union takes two consecutive ids)");
            }
        }
        if (tableIds.put(type, id - 1) == null)
        {
            dirty = true;
        }
    }

    /** Every number of a table is the one of a field: FlatBuffers wants them all. */
    public void checkNoNumberIsMissing()
    {
        ids.forEach((table, tableIds) ->
        {
            for (int id = 0; id < tableIds.size(); id++)
            {
                if (!tableIds.containsValue(id))
                {
                    throw new IllegalStateException("FBS field ids: no field of " + table + " has id " + id + ": renumber " + table + " in m3-fbs-field-ids.txt");
                }
            }
        });
    }

    /**
     * Return the field names previously seen for {@code table} that are NOT
     * in {@code currentFields}. The FBS emitter renders these as
     * {@code (deprecated, id: N)} so the vtable retains its shape after a
     * schema removal — without this, FlatBuffer's contiguous-ID requirement
     * would force an ID renumber.
     */
    public List<String> deprecatedFieldsFor(String table, java.util.Set<String> currentFields)
    {
        LinkedHashMap<String, Integer> tableIds = ids.get(table);
        if (tableIds == null)
        {
            return List.of();
        }
        List<String> deprecated = new java.util.ArrayList<>();
        for (String f : tableIds.keySet())
        {
            if (!currentFields.contains(f))
            {
                deprecated.add(f);
            }
        }
        return deprecated;
    }

    /** Persist the registry. No-op if no changes were made since {@link #load}. */
    public void saveIfDirty() throws IOException
    {
        if (!dirty)
        {
            return;
        }
        saveTo(path);
        dirty = false;
    }

    /**
     * Write the registry to {@code out}, changed or not, leaving the file it was loaded from as it is: how a build that
     * never writes its sources (Bazel) gets the updated registry as an output.
     */
    public void saveTo(Path out) throws IOException
    {
        StringBuilder sb = new StringBuilder();
        sb.append("# FlatBuffer field-ID registry — keeps wire format stable across builds.\n");
        sb.append("# Auto-maintained by RdfFbsSchemaGenerator. Append-only.\n");
        sb.append("# Format: TableName.field_name=ID\n");
        sb.append("\n");
        for (Map.Entry<String, LinkedHashMap<String, Integer>> tEntry : ids.entrySet())
        {
            String table = tEntry.getKey();
            // Within a table, sort by ID for stable output (existing IDs first
            // in numeric order, new ones at the end).
            tEntry.getValue().entrySet().stream()
                    .sorted(Comparator.comparingInt(Map.Entry::getValue))
                    .forEach(fEntry ->
                            sb.append(table).append('.').append(fEntry.getKey())
                                    .append('=').append(fEntry.getValue()).append('\n'));
            sb.append('\n');
        }
        if (out.getParent() != null)
        {
            Files.createDirectories(out.getParent());
        }
        Files.writeString(out, sb.toString(), StandardCharsets.UTF_8);
    }
}
