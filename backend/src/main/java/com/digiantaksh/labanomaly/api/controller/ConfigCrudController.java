package com.digiantaksh.labanomaly.api.controller;

import com.digiantaksh.labanomaly.api.NotFoundException;
import com.digiantaksh.labanomaly.config.EditableCsvTable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;

/**
 * The shared CRUD shape of the five rules-config resources.
 *
 * <p>All five are the same operation over a different {@link EditableCsvTable}, so the behaviour
 * — including what a missing id does and what a create returns — is defined once here rather
 * than drifting across five near-identical controllers.
 *
 * @param <T> the config row type
 */
public abstract class ConfigCrudController<T> {

    /** The table this resource is backed by. */
    protected abstract EditableCsvTable<T> table();

    /** Human-readable resource name, used in error messages. */
    protected abstract String resourceName();

    @GetMapping
    public List<T> list() {
        return table().findAll();
    }

    @GetMapping("/{id}")
    public T get(@PathVariable String id) {
        return table().findById(id)
                .orElseThrow(() -> new NotFoundException("No " + resourceName() + " with id '" + id + "'"));
    }

    /** Creates a row, assigning an id when the body does not carry one. */
    @PostMapping
    public ResponseEntity<T> create(@RequestBody T body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(table().insert(body));
    }

    /** Replaces a row in place. The path id wins over any id in the body. */
    @PutMapping("/{id}")
    public T update(@PathVariable String id, @RequestBody T body) {
        return table().update(id, body)
                .orElseThrow(() -> new NotFoundException("No " + resourceName() + " with id '" + id + "'"));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        if (!table().delete(id)) {
            throw new NotFoundException("No " + resourceName() + " with id '" + id + "'");
        }
        return ResponseEntity.noContent().build();
    }
}
