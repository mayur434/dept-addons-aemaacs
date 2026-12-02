package com.dept.addons.core.audit.content;

import com.dept.addons.core.audit.query.AuditQuery;
import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;
import javax.jcr.RepositoryException;
import org.apache.sling.api.resource.Resource;

/** The component nodes that include an Experience Fragment, with the fragment each one names. */
final class ReferenceReader {

    private final Reading reading;
    private final Partitions partitions;

    ReferenceReader(Reading reading, Partitions partitions) {
        this.reading = reading;
        this.partitions = partitions;
    }

    void read() throws RepositoryException, IOException {
        ContentData.State state = reading.data.state;
        for (String folder : reading.readFolders()) {
            partitions.search(AuditQuery.FRAGMENT_REFERENCES, folder, null, null, state.done, state.split,
                    new Consumer<List<String>>() {
                        @Override
                        public void accept(List<String> paths) {
                            for (String path : paths) {
                                store(path);
                            }
                        }
                    });
        }
        reading.data.checkpoint();
    }

    private void store(String path) {
        String page = Reading.pageOf(path);
        if (page == null) {
            return;
        }
        reading.read();
        Resource node = reading.resolver.getResource(path);
        String target = node == null ? null
                : Reading.fragmentReference(node.getValueMap().get("fragmentVariationPath", String.class));
        if (target != null) {
            // kept in memory for the analysis like the usage pairs, so it counts with them
            reading.pagePairs(1);
            reading.data.add(StageData.REFERENCES, new ContentData.Reference(page, target));
        }
    }
}
