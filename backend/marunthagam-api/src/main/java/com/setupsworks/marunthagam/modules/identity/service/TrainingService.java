package com.setupsworks.marunthagam.modules.identity.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.identity.repository.RolePermissionStore;
import com.setupsworks.marunthagam.modules.identity.repository.TrainingStore;
import com.setupsworks.marunthagam.modules.identity.repository.TrainingStore.Certificate;
import com.setupsworks.marunthagam.modules.identity.repository.TrainingStore.Lesson;
import com.setupsworks.marunthagam.modules.identity.repository.TrainingStore.Question;
import com.setupsworks.marunthagam.modules.identity.repository.TrainingStore.Result;
import com.setupsworks.marunthagam.modules.identity.service.UserAdminService.RoleView;
import com.setupsworks.marunthagam.modules.identity.service.UserAdminService.StaffUser;
import com.setupsworks.marunthagam.modules.identity.service.UserAdminService.StaffUserPage;
import com.setupsworks.marunthagam.modules.identity.service.UserAdminService.StatusFilter;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Staff training (ADM-13). A person's lessons are those whose permission they hold, so they follow the roles of the
 * business, its own roles included. Quizzes are marked here: the screen never receives the answers before an attempt.
 */
@Service
public class TrainingService {

    private final TrainingStore store;
    private final AppUserRepository users;
    private final RolePermissionStore rolePermissions;
    private final UserAdminService userAdmin;
    private final TenantFacade tenants;
    private final PermissionChecker permissions;
    private final TrainingProperties properties;
    private final AuditRecorder audit;
    private final Clock clock;

    TrainingService(TrainingStore store, AppUserRepository users, RolePermissionStore rolePermissions,
            UserAdminService userAdmin, TenantFacade tenants, PermissionChecker permissions,
            TrainingProperties properties, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.users = users;
        this.rolePermissions = rolePermissions;
        this.userAdmin = userAdmin;
        this.tenants = tenants;
        this.permissions = permissions;
        this.properties = properties;
        this.audit = audit;
        this.clock = clock;
    }

    /** CHANGED: passed once, but the lesson was rewritten since. */
    public enum LessonStatus { NOT_STARTED, NOT_PASSED, PASSED, CHANGED }

    @Schema(name = "TrainingQuestion")
    public record QuestionView(int no, String question, List<String> options) {
    }

    @Schema(name = "TrainingLesson")
    public record LessonView(String code, String title, String summary, int minutes, String route, List<String> steps,
            int version, List<QuestionView> questions, int needed, LessonStatus status, int attempts, Instant lastAt) {
    }

    /** {@code current}: covers every lesson the person has today, in its present version. */
    @Schema(name = "TrainingCertificate")
    public record CertificateView(UUID id, String number, String personName, String businessName, List<String> lessons,
            Instant issuedAt, boolean current) {
    }

    @Schema(name = "MyTraining")
    public record MyTraining(List<LessonView> lessons, int passed, boolean canGetCertificate,
            CertificateView certificate, boolean canSeeStaff) {
    }

    @Schema(name = "TrainingMark")
    public record Mark(int no, boolean correct, int answer, String explanation) {
    }

    @Schema(name = "TrainingResult")
    public record AttemptResult(boolean passed, int score, int total, int needed, List<Mark> marks) {
    }

    @Schema(name = "TrainingStaffRow")
    public record StaffRow(UUID userId, String name, List<String> roles, int passed, int lessons, List<String> open,
            Instant lastAt, String certificateNumber, boolean certificateCurrent) {
    }

    @Schema(name = "TrainingStaffPage")
    public record StaffPage(List<StaffRow> items, int page, int size, long totalItems, int totalPages) {
    }

    @Transactional(readOnly = true)
    public MyTraining mine() {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = me();
        List<Lesson> lessons = myLessons();
        Map<String, Result> results = byLesson(store.results(tenantId, List.of(userId)));
        List<LessonView> views = lessons.stream().map(l -> view(l, results.get(l.code()))).toList();
        int passed = passed(lessons, results);
        Certificate last = store.latestCertificate(tenantId, userId).orElse(null);
        boolean current = last != null && covers(last, lessons);
        return new MyTraining(views, passed, !lessons.isEmpty() && passed == lessons.size() && !current,
                last == null ? null : view(last, current), permissions.has(UserAdminService.VIEW));
    }

    /** Marks one attempt. {@code version} is the lesson the person read; a lesson changed meanwhile is read again. */
    @Transactional
    public AttemptResult attempt(String code, int version, List<Integer> answers) {
        Lesson lesson = myLessons().stream().filter(l -> l.code().equals(code)).findFirst()
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "IDENTITY_LESSON_NOT_FOUND",
                        "Lesson not found."));
        if (lesson.version() != version) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "IDENTITY_LESSON_CHANGED",
                    "This lesson has changed. Reload the page and read it again.");
        }
        List<Question> questions = lesson.questions();
        if (answers.size() != questions.size() || IntStream.range(0, questions.size()).anyMatch(
                i -> answers.get(i) == null || answers.get(i) < 1 || answers.get(i) > questions.get(i).options().size())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "IDENTITY_LESSON_ANSWERS_INVALID",
                    "Answer every question.");
        }
        List<Mark> marks = IntStream.range(0, questions.size()).mapToObj(i -> {
            Question q = questions.get(i);
            return new Mark(q.no(), answers.get(i) == q.answer(), q.answer(), q.explanation());
        }).toList();
        int score = (int) marks.stream().filter(Mark::correct).count();
        int needed = properties.needed(questions.size());
        boolean passed = score >= needed;
        store.addAttempt(TenantContext.requireTenantId(), Uuids.v7(), me(), lesson, answers, score, passed,
                clock.instant());
        return new AttemptResult(passed, score, questions.size(), needed, marks);
    }

    /** Gives the certificate, or the one already given when nothing changed since. */
    @Transactional
    public CertificateView issue() {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = me();
        store.lockCertificates(tenantId);
        List<Lesson> lessons = myLessons();
        Certificate last = store.latestCertificate(tenantId, userId).orElse(null);
        if (last != null && covers(last, lessons)) {
            return view(last, true);
        }
        if (lessons.isEmpty() || passed(lessons, byLesson(store.results(tenantId, List.of(userId)))) < lessons.size()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "IDENTITY_TRAINING_NOT_FINISHED",
                    "Pass all your lessons first.");
        }
        AppUser user = users.findByIdAndTenantId(userId, tenantId).orElseThrow(TrainingService::signIn);
        Certificate c = new Certificate(Uuids.v7(), userId, "TRN-%04d".formatted(store.certificates(tenantId) + 1),
                user.getFullName(), tenants.displayName(tenantId).orElse(""),
                lessons.stream().map(Lesson::title).toList(), lessons.stream().map(Lesson::key).toList(),
                clock.instant());
        store.addCertificate(tenantId, c);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.USER, userId,
                "Training certificate " + c.number() + " for " + c.personName()));
        return view(c, true);
    }

    /** Progress of the active people the signed-in person may see on the Users page. */
    @Transactional(readOnly = true)
    public StaffPage staff(String q, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        StaffUserPage people = userAdmin.list(q, StatusFilter.ACTIVE, page, size);
        List<UUID> ids = people.items().stream().map(StaffUser::id).toList();
        List<Lesson> all = store.lessons();
        Map<UUID, List<Result>> results = store.results(tenantId, ids).stream()
                .collect(Collectors.groupingBy(Result::userId));
        Map<UUID, Certificate> certificates = store.latestCertificates(tenantId, ids);
        Set<String> roleCodes = people.items().stream().flatMap(u -> u.roles().stream()).map(RoleView::code)
                .collect(Collectors.toSet());
        Map<String, Set<String>> granted = rolePermissions.effective(tenantId, roleCodes);
        List<StaffRow> rows = people.items().stream().map(u -> {
            Set<String> held = u.roles().stream().map(r -> granted.getOrDefault(r.code(), Set.of()))
                    .flatMap(Collection::stream).collect(Collectors.toSet());
            List<Lesson> lessons = forHolder(all, held::contains);
            Map<String, Result> done = byLesson(results.getOrDefault(u.id(), List.of()));
            Certificate c = certificates.get(u.id());
            return new StaffRow(u.id(), u.fullName(), u.roles().stream().map(RoleView::label).toList(),
                    passed(lessons, done), lessons.size(),
                    lessons.stream().filter(l -> !isPassed(l, done.get(l.code()))).map(Lesson::title).toList(),
                    done.values().stream().map(Result::lastAt).max(Instant::compareTo).orElse(null),
                    c == null ? null : c.number(), c != null && covers(c, lessons));
        }).toList();
        return new StaffPage(rows, people.page(), people.size(), people.totalItems(), people.totalPages());
    }

    // ---------------------------------------------------------------- helpers

    private List<Lesson> myLessons() {
        return forHolder(store.lessons(), permissions::has);
    }

    private static List<Lesson> forHolder(List<Lesson> lessons, Predicate<String> holds) {
        return lessons.stream().filter(l -> l.permission() == null || holds.test(l.permission())).toList();
    }

    private static Map<String, Result> byLesson(List<Result> results) {
        return results.stream().collect(Collectors.toMap(Result::lessonCode, Function.identity()));
    }

    private static int passed(List<Lesson> lessons, Map<String, Result> results) {
        return (int) lessons.stream().filter(l -> isPassed(l, results.get(l.code()))).count();
    }

    private static boolean isPassed(Lesson l, Result r) {
        return r != null && r.passedVersion() != null && r.passedVersion() >= l.version();
    }

    private static boolean covers(Certificate c, List<Lesson> lessons) {
        return new HashSet<>(c.lessonKeys()).containsAll(lessons.stream().map(Lesson::key).toList());
    }

    private LessonView view(Lesson l, Result r) {
        LessonStatus status = r == null ? LessonStatus.NOT_STARTED
                : isPassed(l, r) ? LessonStatus.PASSED
                : r.passedVersion() != null ? LessonStatus.CHANGED : LessonStatus.NOT_PASSED;
        return new LessonView(l.code(), l.title(), l.summary(), l.minutes(), l.route(), l.steps(), l.version(),
                l.questions().stream().map(q -> new QuestionView(q.no(), q.question(), q.options())).toList(),
                properties.needed(l.questions().size()), status, r == null ? 0 : r.attempts(),
                r == null ? null : r.lastAt());
    }

    private static CertificateView view(Certificate c, boolean current) {
        return new CertificateView(c.id(), c.number(), c.personName(), c.businessName(), c.lessons(), c.issuedAt(),
                current);
    }

    private static UUID me() {
        return TenantContext.userId().orElseThrow(TrainingService::signIn);
    }

    private static MarunthagamException signIn() {
        return new MarunthagamException(HttpStatus.UNAUTHORIZED, "COMMON_UNAUTHENTICATED", "Please sign in.");
    }
}
