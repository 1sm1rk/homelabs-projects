package de.homelabs.projects.domain;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;

import de.homelabs.projects.persistence.OverviewRepository;

/** Progress, team and counts, over the projects the caller can read. */
@Service
public class OverviewService {

    /** @param progress share of done items in percent, cancelled ones not counted */
    public record Progress(int items, int progress, List<String> team) {
    }

    public record Totals(int open, int dueSoon, int inProgress, int people, int blocked) {
    }

    public record Overview(Map<UUID, Progress> projects, Totals totals) {
    }

    private final OverviewRepository lines;

    private final UserDirectory users;

    private final AccessService access;

    OverviewService(OverviewRepository lines, UserDirectory users, AccessService access) {
        this.lines = lines;
        this.users = users;
        this.access = access;
    }

    public Overview of(Collection<UUID> projectIds) {
        List<UUID> readable = projectIds.stream().filter(access::canRead).toList();
        List<OverviewRepository.Line> all = lines.lines(readable);
        LocalDate soon = LocalDate.now().plusDays(7);
        Set<String> busy = new HashSet<>();
        int open = 0;
        int dueSoon = 0;
        int inProgress = 0;
        int blocked = 0;
        for (OverviewRepository.Line line : all) {
            if (line.status() == ItemStatus.done || line.status() == ItemStatus.cancelled) {
                continue;
            }
            open++;
            if (line.dueDate() != null && !line.dueDate().isAfter(soon)) {
                dueSoon++;
            }
            if (line.status() == ItemStatus.blocked) {
                blocked++;
            }
            if (line.status() == ItemStatus.in_progress) {
                inProgress++;
                if (line.assigneeSub() != null) {
                    busy.add(line.assigneeSub());
                }
            }
        }
        Map<UUID, Progress> projects = new LinkedHashMap<>();
        for (UUID id : readable) {
            int items = 0;
            int total = 0;
            int done = 0;
            Set<String> subs = new HashSet<>();
            for (OverviewRepository.Line line : all) {
                if (!line.projectId().equals(id)) {
                    continue;
                }
                items++;
                if (line.status() == ItemStatus.cancelled) {
                    continue;
                }
                total++;
                done += line.status() == ItemStatus.done ? 1 : 0;
                if (line.assigneeSub() != null) {
                    subs.add(line.assigneeSub());
                }
            }
            List<String> team = new ArrayList<>(subs.stream().map(users::name).toList());
            team.sort(String.CASE_INSENSITIVE_ORDER);
            projects.put(id, new Progress(items, total == 0 ? 0 : Math.round(100f * done / total), team));
        }
        return new Overview(projects, new Totals(open, dueSoon, inProgress, busy.size(), blocked));
    }
}
