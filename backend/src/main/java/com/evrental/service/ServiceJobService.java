package com.evrental.service;

import com.evrental.common.ConflictException;
import com.evrental.common.NotFoundException;
import com.evrental.common.ValidationException;
import com.evrental.rider.Rider;
import com.evrental.rider.RiderRepository;
import com.evrental.vehicle.Vehicle;
import com.evrental.vehicle.VehicleRepository;
import com.evrental.vehicle.VehicleState;
import com.evrental.vehicle.VehicleStateMachine;
import com.evrental.vehicle.VehicleTransitions;
import java.time.Instant;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The workshop.
 *
 * <p>Everything a job does to a bike goes through
 * {@link VehicleTransitions#transitionState} -- this class never writes
 * vehicles.state itself. That is not politeness between modules: the lifecycle
 * log is written by that method, so a state change made any other way is a
 * state change with no history.
 *
 * <p>Opening and closing a job move the bike in the *same* transaction,
 * because an operator is watching the screen and a bike that is half-moved is
 * a bike nobody can find. The rider's charge leaves on the async pool instead,
 * because it is only read at the next weekly payment run.
 */
@Service
public class ServiceJobService implements ServiceJobFacade {

    /**
     * A retired bike is off the books, and no amount of paperwork brings it
     * back — the state machine gives RETIRED no outgoing edges at all.
     *
     * <p>This is the whole guard, deliberately. An earlier version listed the
     * states a bike was allowed to come *from*, which was a second copy of the
     * state machine's table and promptly disagreed with it: a bike sitting in
     * the yard as Ready to Deploy, which somebody notices a fault on, could not
     * be taken in. The other two cases already have an owner — a bike that is
     * in the workshop is caught by the open-job check just below, and an
     * illegal move is caught by the state machine itself, in its own words.
     */
    private static final Set<VehicleState> NOT_OPENABLE_FROM = EnumSet.of(VehicleState.RETIRED);

    private final ServiceJobRepository jobs;
    private final ServiceJobEventRepository events;
    private final ServiceJobItemRepository items;
    private final QcInspectionRepository inspections;
    private final VehicleRepository vehicles;
    private final RiderRepository riders;
    private final VehicleTransitions vehicleTransitions;
    private final VehicleStateMachine stateMachine;
    private final ApplicationEventPublisher publisher;
    private final ServiceJobCodes codes;
    private final com.evrental.assignment.AssignmentQuery holders;

    public ServiceJobService(ServiceJobRepository jobs,
                             ServiceJobEventRepository events,
                             ServiceJobItemRepository items,
                             QcInspectionRepository inspections,
                             VehicleRepository vehicles,
                             RiderRepository riders,
                             VehicleTransitions vehicleTransitions,
                             VehicleStateMachine stateMachine,
                             ApplicationEventPublisher publisher,
                             ServiceJobCodes codes,
                             com.evrental.assignment.AssignmentQuery holders) {
        this.jobs = jobs;
        this.events = events;
        this.items = items;
        this.inspections = inspections;
        this.vehicles = vehicles;
        this.riders = riders;
        this.vehicleTransitions = vehicleTransitions;
        this.stateMachine = stateMachine;
        this.publisher = publisher;
        this.codes = codes;
        this.holders = holders;
    }

    /**
     * Where a bike goes when the workshop is done with it: back to the rider
     * who still holds it, or into the free pool if nobody does. A bike that
     * passed QC while a rider was on its name used to land in READY_TO_DEPLOY
     * with the assignment still open — two screens disagreeing about one bike.
     */
    private VehicleState releaseTarget(UUID vehicleId) {
        return holders.riderIdHolding(vehicleId).isPresent() ? VehicleState.DEPLOYED : VehicleState.READY_TO_DEPLOY;
    }

    /**
     * The row behind the id a caller sent. The API speaks job codes ("J01"),
     * the same way every screen and URL does; a UUID is still accepted so a
     * ledger row that stored one before V016 can be followed back to its job.
     */
    @Transactional(readOnly = true)
    public UUID resolve(String id) {
        String key = id == null ? "" : id.trim();
        if (key.isEmpty()) {
            throw NotFoundException.of("Service job", id);
        }
        if (UUID_SHAPE.matcher(key).matches()) {
            return UUID.fromString(key);
        }
        return jobs.findByJobCode(key)
                .map(ServiceJob::getId)
                .orElseThrow(() -> NotFoundException.of("Service job", key));
    }

    private static final java.util.regex.Pattern UUID_SHAPE = java.util.regex.Pattern.compile(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    // -----------------------------------------------------------------------
    // Opening
    // -----------------------------------------------------------------------

    /**
     * A job opened from the desk. The rider arrives as a code (R01) — the
     * only name for a rider the API speaks since riders got codes — and is
     * resolved here; the row keeps the UUID. Modules that already hold the
     * UUID come in through {@link #openJob} and skip the lookup.
     */
    @Transactional
    public ServiceJob open(CreateServiceJobRequest request, UUID tenantId, UUID actorUserId, String actorName) {
        UUID riderId = null;
        if (request.riderId() != null && !request.riderId().isBlank()) {
            String code = request.riderId().trim();
            riderId = riders.findByRiderCode(code)
                    .map(Rider::getId)
                    .orElseThrow(() -> NotFoundException.of("Rider", code));
        }
        return open(request, riderId, tenantId, actorUserId, actorName, true);
    }

    /**
     * @param fromDesk whether an operator filled in one of the two job-card
     *                 forms, in which case the intake rules apply. A deboard or
     *                 an exchange arriving through {@link #openJob} has already
     *                 established what happened to the bike and is not asked to
     *                 prove it again.
     */
    private ServiceJob open(CreateServiceJobRequest request, UUID riderId,
                            UUID tenantId, UUID actorUserId, String actorName, boolean fromDesk) {
        Vehicle vehicle = vehicles.findByRegistryId(request.vehicleId().trim())
                // RLS hides another tenant's bike, so "not yours" and "not
                // there" arrive here as the same thing -- which is the answer
                // the caller should get either way.
                .orElseThrow(() -> NotFoundException.of("Vehicle", request.vehicleId()));

        // Asked before the state check, because it is the more useful answer.
        // A bike already in the workshop fails both tests, and "it is already
        // in service" tells the operator what to do next; "a vehicle that is
        // In Service cannot be taken into service" only tells them no. The
        // unique index still backs this up for two callers arriving together.
        jobs.findOpenForVehicle(vehicle.getId()).ifPresent(existing -> {
            throw new ConflictException(openJobMessage(existing));
        });
        if (NOT_OPENABLE_FROM.contains(vehicle.getState())) {
            throw new ConflictException(
                    "A vehicle that is " + vehicle.getState().label() + " cannot be taken into service");
        }
        if (fromDesk) {
            checkIntake(request.source(), vehicle, riderId);
        }

        ServiceQueue queue = request.queue() != null
                ? request.queue()
                : request.damageCategory().defaultQueue();

        ServiceJob job = new ServiceJob();
        job.setTenantId(tenantId);
        job.setJobCode(codes.next(tenantId));
        job.setVehicleId(vehicle.getId());
        job.setRiderId(riderId);
        job.setSource(request.source());
        job.setCategory(ServiceJobCategory.of(request.source()));
        job.setRepairType(request.repairType() == null ? RepairType.REPAIR_ONLY : request.repairType());
        job.setCreatedBy(trimToNull(request.createdBy()));
        job.setTechnician(trimToNull(request.technician()));
        job.setDamageCategory(request.damageCategory());
        job.setQueue(queue);
        job.setStatus(ServiceJobStatus.OPEN);
        job.setDamageNotes(request.damageNotes());
        job.setLocation(request.location());
        job.setReference(request.reference());

        ServiceJob saved = saveOrConflict(job);
        if (request.items() != null && !request.items().isEmpty()) {
            saved.setTotalCostPaise(replaceItems(saved, request.items()));
            jobs.save(saved);
        }

        VehicleState moved = moveIntoService(
                vehicle, queue.vehicleState(),
                "Service job opened — " + queue.label(), actorUserId, actorName);

        log(saved, moved, actorName, openingNote(request, queue));
        return saved;
    }

    /**
     * Who the form is allowed to open a card on.
     *
     * <p>Walk-in & RSA is an active rider's bike, so the rider must be the one
     * holding it — a card filed against a rider who gave the bike back weeks
     * ago bills the wrong person. Hub Service is the other half: a bike that is
     * really back, which the bike's own state is the evidence for.
     *
     * <p>Asked only of the two forms. A deboard or an exchange comes through
     * the facade mid-return, when the bike is still deployed and the assignment
     * is being closed in the same transaction, so neither test would hold.
     */
    private void checkIntake(ServiceJobSource source, Vehicle vehicle, UUID riderId) {
        java.util.Optional<UUID> holder = holders.riderIdHolding(vehicle.getId());
        if (ServiceJobCategory.of(source) == ServiceJobCategory.WALK_IN_RSA) {
            if (riderId == null || !holder.filter(riderId::equals).isPresent()) {
                throw new ValidationException("riderId", "Pick an active rider who has this bike");
            }
            return;
        }
        if (source == ServiceJobSource.RECOVERY && vehicle.getState() != VehicleState.RECOVERY) {
            throw new ValidationException("vehicleId",
                    "Only a bike marked Recovery can be taken in as recovered from a rider");
        }
        if (source == ServiceJobSource.DEBOARD
                && (vehicle.getState() != VehicleState.RETURNED || holder.isPresent())) {
            throw new ValidationException("vehicleId",
                    "Only a bike a rider has handed back can be taken in as returned");
        }
    }

    /** A name somebody typed, or nothing at all — a row of spaces is nobody. */
    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /**
     * Moves a bike into the state its queue implies, returning it first when
     * that is the only legal road.
     *
     * <p>A bike that is out with a rider cannot go straight to Quality Check:
     * the state machine refuses DEPLOYED → QC_PENDING because, in
     * serviceWorkflow.ts's words, "every return must go through QC or service
     * first" — a bike cannot be inspected while it is still out. But the bike
     * physically *is* back; that is why someone is opening a job on it. So the
     * return is recorded rather than skipped, and the lifecycle log ends up
     * saying what actually happened: it came back, then it went to QC.
     *
     * <p>Repair queues need none of this — DEPLOYED → UNDER_REPAIR is a legal
     * edge on purpose, for a roadside repair with no recorded return.
     */
    private VehicleState moveIntoService(Vehicle vehicle, VehicleState target, String note,
                                         UUID actorUserId, String actorName) {
        VehicleState from = vehicle.getState();
        if (!stateMachine.canTransition(from, target)
                && stateMachine.canTransition(from, VehicleState.RETURNED)
                && stateMachine.canTransition(VehicleState.RETURNED, target)) {
            vehicleTransitions.transitionState(
                    vehicle.getId(), VehicleState.RETURNED, "Returned for service", actorUserId, actorName);
        }
        return vehicleTransitions
                .transitionState(vehicle.getId(), target, note, actorUserId, actorName)
                .getState();
    }

    /**
     * The partial unique index is the only thing standing between two
     * simultaneous deboards and two open jobs on one bike. Reading first and
     * writing second would be a race however carefully it were written, so the
     * write is attempted and the violation translated.
     */
    /**
     * Names the job in the way, and says what to do about it. A job whose
     * bike has already been released by QC is only waiting for the money
     * decision, and the operator who meets this message is usually the one
     * who can make it.
     */
    private static String openJobMessage(ServiceJob existing) {
        if (existing.getQueue() == ServiceQueue.READY_TO_DEPLOY) {
            return "This bike's last job (" + existing.getJobCode()
                    + ") passed QC but is still waiting to be closed — close it from the help desk first";
        }
        return "This bike already has an open service job (" + existing.getJobCode() + ")";
    }

    private ServiceJob saveOrConflict(ServiceJob job) {
        try {
            return jobs.saveAndFlush(job);
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("This bike already has an open service job");
        }
    }

    private String openingNote(CreateServiceJobRequest request, ServiceQueue queue) {
        // "Undamaged damage → Quality check" is what the generic form said
        // for a clean bike; a clean bike has no damage to describe.
        String tag = (request.damageCategory() == DamageCategory.NONE
                ? "No damage reported"
                : request.damageCategory().label() + " damage") + " → " + queue.label();
        return request.damageNotes() == null || request.damageNotes().isBlank()
                ? tag
                : tag + ". " + request.damageNotes().trim();
    }

    // -----------------------------------------------------------------------
    // Working
    // -----------------------------------------------------------------------

    /**
     * Queues that mean the bike is waiting on somebody outside the workshop.
     * Each needs the claim or order number, or nobody can chase it.
     */
    private static final Set<ServiceQueue> NEEDS_REFERENCE =
            EnumSet.of(ServiceQueue.WARRANTY, ServiceQueue.INSURANCE, ServiceQueue.PARTS_WAITING);

    /** Leaving the bench — for checking or for the road — needs a name and a record of the work. */
    private static final Set<ServiceQueue> LEAVING_THE_BENCH =
            EnumSet.of(ServiceQueue.QC_PENDING, ServiceQueue.READY_TO_DEPLOY);

    @Transactional
    public ServiceJob update(UUID jobId, UpdateServiceJobRequest request, UUID actorUserId, String actorName) {
        ServiceJob job = openJobForWrite(jobId);
        checkSaveRules(job, request);

        ServiceQueue previousQueue = job.getQueue();
        job.setQueue(request.queue());
        job.setDamageCategory(request.damageCategory());
        if (request.workSummary() != null) {
            job.setWorkSummary(request.workSummary());
        }
        if (request.technician() != null) {
            job.setTechnician(request.technician());
        }
        if (request.reference() != null) {
            job.setReference(request.reference());
        }
        // A job anyone has saved once is no longer merely open.
        job.setStatus(ServiceJobStatus.IN_PROGRESS);

        if (request.items() != null) {
            job.setTotalCostPaise(replaceItems(job, request.items()));
        }

        jobs.save(job);

        VehicleState state = job.getQueue().vehicleState();
        if (previousQueue != job.getQueue()) {
            // The state machine may refuse the move -- a retired bike routed
            // to a repair queue, say. Its 409 is the right answer and names
            // both states in the words on the screen, so it is left alone.
            // An accident bike cannot go straight to QC: the repair it just had
            // is recorded as its own step, so the history reads Accident → Under repair → QC.
            VehicleState from = vehicles.findById(job.getVehicleId()).map(Vehicle::getState).orElse(null);
            VehicleState target = job.getQueue().vehicleState();
            if (from != null && !stateMachine.canTransition(from, target)
                    && stateMachine.canTransition(from, VehicleState.UNDER_REPAIR)
                    && stateMachine.canTransition(VehicleState.UNDER_REPAIR, target)) {
                vehicleTransitions.transitionState(
                        job.getVehicleId(), VehicleState.UNDER_REPAIR, "Repaired", actorUserId, actorName);
            }
            state = vehicleTransitions.transitionState(
                    job.getVehicleId(), job.getQueue().vehicleState(),
                    "Moved to " + job.getQueue().label(), actorUserId, actorName).getState();
        }

        log(job, state, actorName, updateNote(request));
        return job;
    }

    /**
     * The rules that used to live only in the browser.
     *
     * <p>Every one of these came from `mocks/serviceJobs.ts`, where the screens
     * have relied on them since the prototype — and where the API could not see
     * them. Their messages are the mock's own wording, so a screen that already
     * prints one keeps printing the same sentence.
     */
    private void checkSaveRules(ServiceJob job, UpdateServiceJobRequest request) {
        if (!hasServiceNote(request.note())) {
            throw new ValidationException("note",
                    "Write what you found, or why you are making this change");
        }
        // The queue the job is heading to, which is what the rules are about --
        // a bike already sitting in Parts Waiting is not the question.
        ServiceQueue target = request.queue();
        if (NEEDS_REFERENCE.contains(target) && isBlank(effective(request.reference(), job.getReference()))) {
            throw new ValidationException("reference",
                    "Add the claim number, or say which parts you are waiting for");
        }
        if (LEAVING_THE_BENCH.contains(target)) {
            if (isBlank(effective(request.technician(), job.getTechnician()))) {
                throw new ValidationException("technician",
                        "Say who did the work before QC or before the bike goes back out");
            }
            if (isBlank(effective(request.workSummary(), job.getWorkSummary()))) {
                throw new ValidationException("workSummary",
                        "Write what you did, or say that no repair was needed, "
                                + "before QC or before the bike goes back out");
            }
        }
    }

    /**
     * A note that says something.
     *
     * <p>Mirrors hasServiceNote() in lib/serviceWorkflow.ts, including the odd
     * bit: a leading "QC passed:" or "QC failed:" is stripped before deciding,
     * because the prefix is the screen's doing and says nothing about what the
     * person actually found.
     */
    private static boolean hasServiceNote(String note) {
        return note != null && !note.replaceFirst("(?i)^QC (passed|failed):\\s*", "").isBlank();
    }

    /** What the field will hold after this save: what was sent, or what is already there. */
    private static String effective(String incoming, String existing) {
        return incoming != null ? incoming : existing;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /**
     * The operator's own words, always.
     *
     * <p>There used to be a generated fallback here — "Moved from Minor repair
     * to Waiting for parts" — for saves that arrived without a note. Since
     * checkSaveRules() started requiring one, that branch could never run, and
     * a fallback that cannot fire is worse than none: it reads as a guarantee
     * the code no longer makes. The queue change is on the event row anyway.
     */
    private String updateNote(UpdateServiceJobRequest request) {
        return request.note().trim();
    }

    /** Replaces every cost line and returns the new total. */
    private long replaceItems(ServiceJob job, List<ServiceJobItemRequest> lines) {
        items.deleteByJobId(job.getId());
        // Flushed before the inserts so the delete cannot be reordered after
        // them and take the new rows with it.
        items.flush();

        long total = 0;
        for (ServiceJobItemRequest line : lines) {
            com.evrental.common.Money.requireWholeRupees("items", line.costPaise());
            ServiceJobItem item = new ServiceJobItem();
            item.setTenantId(job.getTenantId());
            item.setJobId(job.getId());
            item.setLabel(line.label().trim());
            item.setCostPaise(line.costPaise());
            item.setKind(line.kindOrDefault());
            items.save(item);
            total += line.costPaise();
        }
        return total;
    }

    // -----------------------------------------------------------------------
    // Quality check
    // -----------------------------------------------------------------------

    @Transactional
    public QcInspection submitQc(UUID jobId, SubmitQcRequest request, UUID actorUserId, String actorName) {
        ServiceJob job = openJobForWrite(jobId);

        Map<String, Boolean> checks = validatedChecks(request.checks());
        boolean passed = QcChecks.allPassed(checks);
        // A fail sends the bike back to the bench; without a reason it goes
        // back with nothing to fix.
        if (!passed && (request.notes() == null || request.notes().isBlank())) {
            throw new ValidationException("notes", "Say what failed so the workshop knows what to fix");
        }

        QcInspection inspection = new QcInspection();
        inspection.setTenantId(job.getTenantId());
        inspection.setJobId(job.getId());
        inspection.setVehicleId(job.getVehicleId());
        inspection.setChecks(checks);
        inspection.setPassed(passed);
        inspection.setInspector(request.inspector().trim());
        inspection.setNotes(request.notes());
        // Flushed now, not at commit: inspectedOn is generated on insert and
        // the response is built from this instance before the transaction
        // ends, so without the flush the decision went back with no timestamp.
        inspections.saveAndFlush(inspection);

        // A pass sends the bike back to the fleet; a fail sends it back to the
        // bench. Either way the queue and the bike move together, because a
        // bike marked Ready to Deploy while its job sits in QC is a bike two
        // screens disagree about.
        ServiceQueue nextQueue = passed ? ServiceQueue.READY_TO_DEPLOY : reworkQueueFor(job);
        job.setQueue(nextQueue);
        // A routine check that found nothing and cost nothing has no money
        // decision left to make, so it closes itself. Left open, it sat on
        // the bike as "an open service job" and refused the bike's next
        // return — a new bike could be checked and assigned, then never
        // exchanged or deboarded. A repair stays open until the fleet says
        // who pays, as before.
        boolean nothingToBill = passed
                && job.getDamageCategory() == DamageCategory.NONE
                && job.getTotalCostPaise() == 0;
        if (nothingToBill) {
            job.setStatus(ServiceJobStatus.CLOSED);
            job.setLiability(ServiceLiability.COMPANY);
            job.setClosedOn(Instant.now());
        } else {
            job.setStatus(ServiceJobStatus.IN_PROGRESS);
        }
        jobs.save(job);

        VehicleState target = passed ? releaseTarget(job.getVehicleId()) : nextQueue.vehicleState();
        VehicleState state = vehicleTransitions.transitionState(
                job.getVehicleId(), target,
                passed
                        ? (target == VehicleState.DEPLOYED ? "QC passed — back with the rider" : "QC passed")
                        : "QC failed — back for rework",
                actorUserId, actorName).getState();

        log(job, state, actorName, nothingToBill
                ? qcNote(passed, checks) + "; nothing to bill, so the check is closed"
                : qcNote(passed, checks));
        return inspection;
    }

    /**
     * Where a failed bike goes back to. Its damage category is the best
     * evidence of how much work is left; a bike that arrived undamaged and
     * still failed QC has something wrong that nobody has categorised yet, so
     * it goes for assessment rather than to a repair bench nobody chose.
     */
    private ServiceQueue reworkQueueFor(ServiceJob job) {
        ServiceQueue fromDamage = job.getDamageCategory().defaultQueue();
        return fromDamage.isRepair() ? fromDamage : ServiceQueue.ASSESSMENT;
    }

    private Map<String, Boolean> validatedChecks(Map<String, Boolean> submitted) {
        List<String> missing = QcChecks.missingFrom(submitted);
        if (!missing.isEmpty()) {
            throw new ValidationException("checks",
                    "Every safety check must be answered. Missing: " + String.join(", ", missing));
        }
        List<String> unknown = QcChecks.unknownIn(submitted);
        if (!unknown.isEmpty()) {
            throw new ValidationException("checks",
                    "Unknown safety check: " + String.join(", ", unknown));
        }
        // Rebuilt in the canonical order so a stored inspection reads the same
        // way whatever order the client happened to serialise it in.
        Map<String, Boolean> ordered = new LinkedHashMap<>();
        for (String name : QcChecks.REQUIRED) {
            ordered.put(name, submitted.get(name));
        }
        return ordered;
    }

    private String qcNote(boolean passed, Map<String, Boolean> checks) {
        if (passed) {
            return "QC passed — all nine checks clear";
        }
        List<String> failed = QcChecks.REQUIRED.stream()
                .filter(name -> !Boolean.TRUE.equals(checks.get(name)))
                .toList();
        return "QC failed on " + String.join(", ", failed);
    }

    // -----------------------------------------------------------------------
    // Closing
    // -----------------------------------------------------------------------

    @Transactional
    public ServiceJob close(UUID jobId, CloseServiceJobRequest request, UUID actorUserId, String actorName) {
        // Locked, not merely read: two closes racing would otherwise both see
        // an open job and both raise a charge, and a rider billed twice for
        // one repair is the failure this module must not have.
        ServiceJob job = jobs.findByIdForUpdate(jobId)
                .orElseThrow(() -> NotFoundException.of("Service job", jobId));
        if (job.isClosed()) {
            // A clean check closes itself on the QC pass, and the job screen's
            // "Pass QC and release" then sends the close it always sent. With
            // nothing to bill there is no second decision to make, so the
            // close is answered with the job as it stands — the same answer a
            // retry after a timeout gets. A close that carries a cost for a
            // job already closed is still refused: that would be money
            // nobody decided on.
            if (carriesNoCost(request)) {
                return job;
            }
            throw new ConflictException("This job is already closed");
        }
        // Billing a rider who is not on the bike bills nobody: the charge would
        // be raised against a null id and quietly vanish. From the mock, where
        // the screens have relied on this since the prototype.
        if (request.liability().raisesCharge() && job.getRiderId() == null) {
            throw new ValidationException("liability",
                    "No rider is on this bike, so the company has to cover the cost.");
        }
        if (isBlank(effective(request.technician(), job.getTechnician()))) {
            throw new ValidationException("technician", "Enter who resolved the ticket");
        }

        // The lines the job will close with, whether they arrived with this
        // request or were priced earlier. Both rules below are about parts.
        long partsTotal = partsTotalOf(job, request);
        if (job.getRepairType().requiresParts() && partsTotal <= 0) {
            throw new ValidationException("items", "Add the spare parts used");
        }
        boolean walkIn = job.getCategory() == ServiceJobCategory.WALK_IN_RSA;
        if (walkIn) {
            job.setPartsPaidPaise(checkedPartsPaid(request, partsTotal));
        }

        if (request.items() != null) {
            job.setTotalCostPaise(replaceItems(job, request.items()));
        }
        if (request.technician() != null) {
            job.setTechnician(request.technician());
        }
        job.setLiability(request.liability());
        job.setStatus(ServiceJobStatus.CLOSED);
        job.setClosedOn(Instant.now());
        jobs.save(job);

        VehicleState state = releaseIfRoadworthy(job, actorUserId, actorName);

        log(job, state, actorName, closingNote(request, job));

        // Walk-in & RSA: only the unpaid spare parts are the rider's. Labour on
        // a bike the rider is still riding is the company's, and a parts bill
        // settled at the counter leaves nothing to carry over. A hub job bills
        // the whole total, as it always has.
        long billed = walkIn ? partsTotal - job.getPartsPaidPaise() : job.getTotalCostPaise();
        if (request.liability() == ServiceLiability.COMPANY) {
            // Not billed, but recorded: what the company absorbs shows on the
            // rider's account and in the repair-cost totals. A walk-in's parts
            // paid at the counter were the rider's, so they are not counted.
            billed = job.getTotalCostPaise() - (walkIn ? job.getPartsPaidPaise() : 0);
        }
        boolean record = request.liability() == ServiceLiability.COMPANY
                ? billed > 0 && job.getRiderId() != null
                : !walkIn || billed > 0;
        if (record) {
            // Published inside the transaction but delivered after it commits
            // (@TransactionalEventListener in the money module): a charge for
            // a close that then rolled back is a rider billed for work that
            // did not happen.
            publisher.publishEvent(new ServiceJobClosedEvent(
                    job.getTenantId(), job.getId(), job.getVehicleId(),
                    job.getRiderId(), job.getLiability(), billed));
        }
        return job;
    }

    /**
     * What the spare parts come to on the lines this close will leave behind:
     * the request's own, when it sends them, otherwise the ones priced earlier.
     */
    private long partsTotalOf(ServiceJob job, CloseServiceJobRequest request) {
        if (request.items() != null) {
            return request.items().stream()
                    .filter(line -> line.kindOrDefault() == ServiceJobItemKind.PART)
                    .mapToLong(ServiceJobItemRequest::costPaise).sum();
        }
        return items.findByJobId(job.getId()).stream()
                .filter(item -> item.getKind() == ServiceJobItemKind.PART)
                .mapToLong(ServiceJobItem::getCostPaise).sum();
    }

    /** The counter payment on a walk-in close, once it is a payment that could have happened. */
    private static long checkedPartsPaid(CloseServiceJobRequest request, long partsTotal) {
        // Any payer may cover a walk-in, the deposit included: whenever a rider
        // is on the job the deposit can answer for it. Taking it from a rider
        // still on the bike leaves the deposit short; the account says by how
        // much (Account.depositShort) so it can be topped up.
        long paid = request.partsPaidPaise() == null ? 0 : request.partsPaidPaise();
        com.evrental.common.Money.requireWholeRupees("partsPaidPaise", paid);
        if (paid > partsTotal) {
            throw new ValidationException("partsPaidPaise",
                    "Parts paid cannot be more than the spare parts total");
        }
        return paid;
    }

    private static boolean carriesNoCost(CloseServiceJobRequest request) {
        return request.items() == null
                || request.items().stream().allMatch(item -> item.costPaise() == 0);
    }

    /**
     * Puts the bike back in the fleet, but only if it has earned it.
     *
     * <p>Closing a job is a decision about money, not about whether a bike is
     * safe: QC is what releases it (UNDER_REPAIR → QC_PENDING →
     * READY_TO_DEPLOY, and the state machine allows no shortcut). So a job
     * closed after a passed QC finds the bike already released and this is a
     * no-op; a job closed while the bike is still on the bench leaves it on the
     * bench. Forcing the move would be the paperwork declaring a bike
     * roadworthy that nobody has checked.
     *
     * <p>Deliberately not an error either. Refusing to close would leave the
     * fleet unable to settle a written-off bike, and the activity log records
     * which of the two happened.
     */
    private VehicleState releaseIfRoadworthy(ServiceJob job, UUID actorUserId, String actorName) {
        Vehicle vehicle = vehicles.findById(job.getVehicleId())
                .orElseThrow(() -> NotFoundException.of("Vehicle", job.getVehicleId()));
        VehicleState target = releaseTarget(job.getVehicleId());
        if (!stateMachine.canTransition(vehicle.getState(), target)) {
            return vehicle.getState();
        }
        return vehicleTransitions
                .transitionState(job.getVehicleId(), target,
                        target == VehicleState.DEPLOYED ? "Released from service — back with the rider" : "Released from service",
                        actorUserId, actorName)
                .getState();
    }

    private String closingNote(CloseServiceJobRequest request, ServiceJob job) {
        if (request.note() != null && !request.note().isBlank()) {
            return request.note().trim();
        }
        return "Closed — " + job.getLiability().name().toLowerCase() + " pays "
                + (job.getTotalCostPaise() / 100) + " rupees";
    }

    // -----------------------------------------------------------------------
    // The facade other modules call
    // -----------------------------------------------------------------------

    @Override
    @Transactional
    public ServiceJob openJob(UUID tenantId, String vehicleId, UUID riderId, ServiceJobSource source,
                              DamageCategory damage, String damageNotes, String actor) {
        // Callers here already hold the rider's UUID (an assignment row), so
        // the request carries no code and the UUID goes straight through.
        // No repair type, executive or technician: a return decides none of
        // them, and the workshop fills them in as it works.
        return open(new CreateServiceJobRequest(
                vehicleId, null, source, damage, damageNotes, null, null, null, null, null, null, null),
                riderId, tenantId, null, actor, false);
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.Optional<ServiceJob> openJobFor(String vehicleId) {
        return vehicles.findByRegistryId(vehicleId.trim())
                .flatMap(vehicle -> jobs.findOpenForVehicle(vehicle.getId()));
    }

    @Override
    @Transactional
    public void recordReturnOnOpenJob(UUID jobId, UUID riderId, ServiceJobSource source,
                                      DamageCategory condition, String damageNotes, String actor) {
        ServiceJob job = openJobForWrite(jobId);
        if (job.getRiderId() == null) {
            job.setRiderId(riderId);
        }
        // The worse of the two assessments stands: a bike taken in for a
        // routine check and handed back with a cracked panel is a repair.
        if (condition.ordinal() > job.getDamageCategory().ordinal()) {
            job.setDamageCategory(condition);
        }
        // The handoff the split calls for: the card was opened on an active
        // rider's bike, and the rider has just given that bike back, so the
        // workshop owns it from here. Still one card, with its history intact.
        boolean movedToHub = job.getCategory() == ServiceJobCategory.WALK_IN_RSA;
        if (movedToHub) {
            job.setCategory(ServiceJobCategory.HUB);
        }
        jobs.save(job);
        String what = source == ServiceJobSource.EXCHANGE ? "swapped onto another bike" : "handed the bike back";
        Vehicle vehicle = vehicles.findById(job.getVehicleId())
                .orElseThrow(() -> NotFoundException.of("Vehicle", job.getVehicleId()));
        log(job, vehicle.getState(), actor, "Rider " + what + " while the bike was in the workshop — "
                + condition.label().toLowerCase() + (damageNotes == null || damageNotes.isBlank() ? "" : ". " + damageNotes.trim()));
        if (movedToHub) {
            log(job, vehicle.getState(), actor, "Moved to Hub Service — rider returned the bike");
        }
    }

    // -----------------------------------------------------------------------
    // Shared
    // -----------------------------------------------------------------------

    /** A job that exists and can still be written to. */
    private ServiceJob openJobForWrite(UUID jobId) {
        ServiceJob job = jobs.findById(jobId)
                .orElseThrow(() -> NotFoundException.of("Service job", jobId));
        if (job.isClosed()) {
            throw new ConflictException("This job is closed and cannot be changed");
        }
        return job;
    }

    private void log(ServiceJob job, VehicleState state, String actor, String note) {
        ServiceJobEvent event = new ServiceJobEvent();
        event.setTenantId(job.getTenantId());
        event.setJobId(job.getId());
        event.setQueue(job.getQueue());
        event.setVehicleState(state);
        event.setActor(actor);
        event.setNote(note == null ? "" : note);
        events.save(event);
    }
}
