package pl.grupanet.eakademik.reservation.services.laundry;

import lombok.NonNull;
import org.commons.DormitoryId;
import org.commons.RoomNumber;
import org.commons.SlotNumber;
import org.commons.time.TimeSlot;
import org.commons.users.ResidentId;
import org.commons.users.StaffId;
import pl.grupanet.eakademik.dormitory.DormitorySpecification;
import pl.grupanet.eakademik.dormitory.repositories.DormitoryRepository;
import pl.grupanet.eakademik.dormitory.slots.ChooseSlotsCalculator;
import pl.grupanet.eakademik.dormitory.slots.SlotsCalculator;
import pl.grupanet.eakademik.dormitory.slots.SlotsRoomSpecification;
import pl.grupanet.eakademik.reservation.LaundryReservationRepository;
import pl.grupanet.eakademik.reservation.ReservationId;
import pl.grupanet.eakademik.reservation.dto.ReservationStatus;
import pl.grupanet.eakademik.reservation.dto.TermSnapshot;
import pl.grupanet.eakademik.reservation.services.dto.ReservationByDateDTO;
import pl.grupanet.eakademik.reservation.services.dto.ReservationByRoomsDTO;
import pl.grupanet.eakademik.reservation.services.dto.ReservationDTO;
import pl.grupanet.eakademik.user.UserProfileRepository;
import pl.grupanet.eakademik.user.dto.ResidentDto;
import pl.grupanet.eakademik.user.dto.StaffDto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

class AppLaundryReservationService implements LaundryReservationService {

    private record UserData(DormitoryId dormitoryId, boolean isStaff) {
    }

    private final UserProfileRepository userProfileRepository;
    private final LaundryReservationRepository laundryReservationRepository;
    private final ReservationContext reservationContext;
    private final DormitoryRepository dormitoryRepository;

    public AppLaundryReservationService(UserProfileRepository userProfileRepository,
                                        LaundryReservationRepository laundryReservationRepository,
                                        ReservationContext reservationContext,
                                        DormitoryRepository dormitoryRepository) {
        this.userProfileRepository = userProfileRepository;
        this.laundryReservationRepository = laundryReservationRepository;
        this.reservationContext = reservationContext;
        this.dormitoryRepository = dormitoryRepository;
    }

    @Override
    public List<ReservationDTO> findReservations(UUID finderUUID, LocalDateTime reservationDate,
                                                 String roomToReserveId, List<ReservationStatus> statuses) {
        UserData userData = resolveUserData(finderUUID);
        DormitorySpecification specification = dormitoryRepository.get(userData.dormitoryId());
        RoomNumber roomNumber = new RoomNumber(roomToReserveId);

        return findReservationsForRoom(specification, userData, finderUUID, reservationDate, roomNumber, statuses);
    }

    @Override
    public ReservationByRoomsDTO findReservations(UUID finderUUID, LocalDateTime reservationDate,
                                                  List<ReservationStatus> statuses) {
        UserData userData = resolveUserData(finderUUID);
        DormitorySpecification specification = dormitoryRepository.get(userData.dormitoryId());

        return findReservationsForAllRooms(specification, userData, finderUUID, reservationDate, statuses);
    }

    @Override
    public ReservationByDateDTO findReservations(UUID finderUUID, List<LocalDateTime> reservationDates,
                                                 List<ReservationStatus> statuses) {
        UserData userData = resolveUserData(finderUUID);
        DormitorySpecification specification = dormitoryRepository.get(userData.dormitoryId());

        HashMap<LocalDate, ReservationByRoomsDTO> dates = new HashMap<>();
        for (LocalDateTime reservationDate : reservationDates) {
            dates.put(
                    reservationDate.toLocalDate(),
                    findReservationsForAllRooms(specification, userData, finderUUID, reservationDate, statuses)
            );
        }

        return new ReservationByDateDTO(dates);
    }

    private ReservationByRoomsDTO findReservationsForAllRooms(DormitorySpecification specification,
                                                              UserData userData,
                                                              UUID finderUUID,
                                                              LocalDateTime reservationDate,
                                                              List<ReservationStatus> statuses) {
        SlotsRoomSpecification slotsRoomSpecification = specification.slotsRoomSpecification();
        HashMap<String, List<ReservationDTO>> rooms = new HashMap<>();

        for (RoomNumber roomNumber : slotsRoomSpecification.getRooms()) {
            List<ReservationDTO> roomReservations = findReservationsForRoom(
                    specification, userData, finderUUID, reservationDate, roomNumber, statuses
            );
            rooms.put(roomNumber.toString(), roomReservations);
        }

        return new ReservationByRoomsDTO(rooms);
    }

    private List<ReservationDTO> findReservationsForRoom(DormitorySpecification specification,
                                                         UserData userData,
                                                         UUID finderUUID,
                                                         LocalDateTime reservationDate,
                                                         RoomNumber roomNumber,
                                                         List<ReservationStatus> statuses) {
        ChooseSlotsCalculator chooser = specification.slotsRoomSpecification()
                .getCalculatorByRoomName(roomNumber);
        if (chooser == null) {
            throw new IllegalArgumentException("Room not found: " + roomNumber);
        }
        SlotsCalculator slotsCalculator = chooser.choose(reservationDate);

        return getTermSnapshots(
                slotsCalculator,
                roomNumber,
                userData,
                finderUUID,
                slotsCalculator.generateSlotIds(),
                statuses,
                reservationDate.toLocalDate()
        );
    }

    private List<ReservationDTO> getTermSnapshots(@NonNull SlotsCalculator slotsCalculator,
                                                  @NonNull RoomNumber roomNumber,
                                                  @NonNull UserData userData,
                                                  @NonNull UUID finderUUID,
                                                  @NonNull List<SlotNumber> slotNumbers,
                                                  @NonNull List<ReservationStatus> statuses,
                                                  @NonNull LocalDate reservationDate) {
        if (statuses.isEmpty() || slotNumbers.isEmpty()) {
            return List.of();
        }

        DormitoryId dormitoryId = userData.dormitoryId();
        // OPEN terms are synthesized from absent DB rows, so query all persisted statuses to avoid false OPENs.
        List<ReservationStatus> dbStatuses = statuses.contains(ReservationStatus.OPEN)
                ? List.of(ReservationStatus.RESERVED, ReservationStatus.ACCEPTED)
                : statuses;

        List<TermSnapshot> termSnapshots = laundryReservationRepository.findAllTermsForSlotAndDate(
                dormitoryId,
                slotNumbers,
                dbStatuses,
                List.of(reservationDate)
        );

        Map<ReservationId, List<TermSnapshot>> termSnapshotsById = termSnapshots.stream()
                .collect(Collectors.groupingBy(TermSnapshot::id));

        List<TermSnapshot> visibleSnapshots = new ArrayList<>();
        for (SlotNumber slotId : slotNumbers) {
            ReservationId expectedId = new ReservationId(dormitoryId, roomNumber, slotId);
            List<TermSnapshot> slotSnapshots = termSnapshotsById.get(expectedId);

            if (slotSnapshots == null || slotSnapshots.isEmpty()) {
                if (statuses.contains(ReservationStatus.OPEN)) {
                    visibleSnapshots.add(TermSnapshot.createOpenTerm(expectedId, reservationDate));
                }
                continue;
            }

            for (TermSnapshot termSnapshot : slotSnapshots) {
                if (statuses.contains(termSnapshot.status()) && isVisibleForUser(termSnapshot, finderUUID, userData.isStaff())) {
                    visibleSnapshots.add(termSnapshot);
                }
            }
        }

        List<ResidentId> residentIds = visibleSnapshots.stream()
                .map(TermSnapshot::ownerId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        List<StaffId> staffIds = visibleSnapshots.stream()
                .map(TermSnapshot::acceptedById)
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        Map<ResidentId, ResidentDto> residentsById = residentIds.isEmpty()
                ? Map.of()
                : userProfileRepository.findByResidentIds(residentIds);

        Map<StaffId, StaffDto> staffById = staffIds.isEmpty()
                ? Map.of()
                : userProfileRepository.findByStaffIds(staffIds);

        return visibleSnapshots.stream()
                .map(snapshot -> toDto(
                        snapshot,
                        slotsCalculator.calculateSlotHoursById(snapshot.id().slotNumber()),
                        snapshot.ownerId() != null ? residentsById.get(snapshot.ownerId()) : null,
                        snapshot.acceptedById() != null ? staffById.get(snapshot.acceptedById()) : null
                ))
                .toList();
    }

    private boolean isVisibleForUser(TermSnapshot snapshot, UUID finderUUID, boolean isStaff) {
        if (isStaff || snapshot.ownerId() == null) {
            return true;
        }
        return snapshot.ownerId().equals(new ResidentId(finderUUID));
    }

    private UserData resolveUserData(@NonNull UUID finderUUID) {
        try {
            ResidentDto residentDto = userProfileRepository.findByResidentId(new ResidentId(finderUUID));
            return new UserData(residentDto.dormitoryId(), false);
        } catch (Exception e) {
            StaffDto staffDto = userProfileRepository.findByStaffId(new StaffId(finderUUID));
            return new UserData(staffDto.dormitoryId(), true);
        }
    }

    @Override
    public ReservationDTO reserve(UUID residentUUID, LocalDateTime reservationDate,
                                  String roomToReserveId, int slotNumberId) {
        ReservationContextDto context = reservationContext.prepareContext(
                residentUUID, reservationDate, roomToReserveId, slotNumberId
        );

        TermSnapshot termSnapshot = laundryReservationRepository.reserve(
                context.reservationId(),
                context.residentDto().id(),
                reservationDate.toLocalDate()
        );

        return toDto(termSnapshot, context.timeSlot(), context.residentDto(), null);
    }

    @Override
    public ReservationDTO accept(UUID residentUUID, UUID staffUUID, LocalDateTime reservationDate,
                                 String roomToReserveId, int slotNumberId) {
        ReservationContextDto context = reservationContext.prepareContext(
                residentUUID, reservationDate, roomToReserveId, slotNumberId
        );
        StaffDto staffDto = userProfileRepository.findByStaffId(new StaffId(staffUUID));
        ensureSameDormitory(staffDto, context.residentDto());

        TermSnapshot termSnapshot = laundryReservationRepository.accept(
                context.reservationId(),
                context.residentDto().id(),
                staffDto.id(),
                reservationDate.toLocalDate()
        );

        return toDto(termSnapshot, context.timeSlot(), context.residentDto(), staffDto);
    }

    @Override
    public ReservationDTO cancelByStaff(UUID residentUUID, UUID staffUUID, LocalDateTime reservationDate,
                                        String roomToReserveId, int slotNumberId) {
        ReservationContextDto context = reservationContext.prepareContext(
                residentUUID, reservationDate, roomToReserveId, slotNumberId
        );
        StaffDto staffDto = userProfileRepository.findByStaffId(new StaffId(staffUUID));
        ensureSameDormitory(staffDto, context.residentDto());

        TermSnapshot termSnapshot = laundryReservationRepository.cancelByStaff(
                context.reservationId(),
                context.residentDto().id(),
                staffDto.id(),
                reservationDate.toLocalDate()
        );

        return toDto(termSnapshot, context.timeSlot(), context.residentDto(), staffDto);
    }

    private void ensureSameDormitory(StaffDto staffDto, ResidentDto residentDto) {
        if (!staffDto.dormitoryId().equals(residentDto.dormitoryId())) {
            throw new IllegalArgumentException("Staff and resident belong to different dormitories");
        }
    }

    @Override
    public ReservationDTO cancelByOwner(UUID residentUUID, LocalDateTime reservationDate,
                                        String roomToReserveId, int slotNumberId) {
        ReservationContextDto context = reservationContext.prepareContext(
                residentUUID, reservationDate, roomToReserveId, slotNumberId
        );

        TermSnapshot termSnapshot = laundryReservationRepository.cancelByOwner(
                context.reservationId(),
                context.residentDto().id(),
                reservationDate.toLocalDate()
        );

        return toDto(termSnapshot, context.timeSlot(), context.residentDto(), null);
    }

    private ReservationDTO toDto(@NonNull TermSnapshot termSnapshot,
                                 @NonNull TimeSlot timeSlot,
                                 ResidentDto residentDto,
                                 StaffDto approvedBy) {
        ReservationId reservationId = termSnapshot.id();
        return new ReservationDTO(
                reservationId.roomNumber().toString(),
                timeSlot,
                reservationId.slotNumber().getNumberAsInt(),
                termSnapshot.status(),
                residentDto != null ? residentDto.toCommonDto() : null,
                approvedBy != null ? approvedBy.toCommonDto() : null
        );
    }
}