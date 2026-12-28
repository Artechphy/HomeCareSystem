package com.homecare.service.agreement;

import com.homecare.contract.M1PlatformFacade;
import com.homecare.contract.ServiceItemDto;
import com.homecare.contract.visit.VisitTypes.Item;
import com.homecare.domain.agreement.M4Error;
import com.homecare.domain.agreement.Money;
import com.homecare.domain.agreement.PlanTerms;
import com.homecare.entity.agreement.M4ContractServiceEntity;
import com.homecare.entity.agreement.M4RecurringPlanEntity;
import com.homecare.mapper.agreement.ContractServiceMapper;
import com.homecare.mapper.agreement.PlanWeekdayMapper;
import com.homecare.controller.agreement.M4Requests;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 条款校验与版本规则读写：周/月规则、窗口整分钟、服务项去重与分钟合计、月薪非负两位小数，
 * 以及服务目录有效性与劳务技能覆盖校验。
 */
@Component
public class TermsValidator {

    private final PlanWeekdayMapper weekdays;
    private final ContractServiceMapper planServices;

    public TermsValidator(PlanWeekdayMapper weekdays, ContractServiceMapper planServices) {
        this.weekdays = weekdays;
        this.planServices = planServices;
    }

    public PlanTerms validate(M4Requests.TermsInput input) {
        if (input == null) {
            throw M4Error.INVALID_TERMS.exception("缺少合同条款");
        }
        String frequency = input.frequency();
        if (!"WEEKLY".equals(frequency) && !"MONTHLY".equals(frequency)) {
            throw M4Error.INVALID_TERMS.exception("周期单位只能是 WEEKLY 或 MONTHLY");
        }
        List<Integer> weekdayList = null;
        Integer monthDay = null;
        if ("WEEKLY".equals(frequency)) {
            if (input.weekdays() == null || input.weekdays().isEmpty() || input.monthDay() != null) {
                throw M4Error.INVALID_TERMS.exception("周规则必须给出周几集合且不能包含每月日期");
            }
            Set<Integer> seen = new HashSet<>();
            for (Integer day : input.weekdays()) {
                if (day == null || day < 1 || day > 7 || !seen.add(day)) {
                    throw M4Error.INVALID_TERMS.exception("周几须为 1-7 且不得重复");
                }
            }
            weekdayList = input.weekdays().stream().sorted().toList();
        } else {
            if (input.monthDay() == null || input.monthDay() < 1 || input.monthDay() > 31
                    || (input.weekdays() != null && !input.weekdays().isEmpty())) {
                throw M4Error.INVALID_TERMS.exception("月规则必须给出 1-31 的每月日期且不能包含周几集合");
            }
            monthDay = input.monthDay();
        }

        LocalTime start = input.startTime();
        LocalTime end = input.endTime();
        if (start == null || end == null || !start.isBefore(end) || end.isAfter(LocalTime.of(23, 59))) {
            throw M4Error.INVALID_TERMS.exception("服务窗口开始时刻必须早于结束时刻");
        }
        if (start.getSecond() != 0 || start.getNano() != 0 || end.getSecond() != 0 || end.getNano() != 0) {
            throw M4Error.INVALID_TERMS.exception("服务窗口时刻须精确到分钟");
        }

        if (input.items() == null || input.items().isEmpty()) {
            throw M4Error.INVALID_TERMS.exception("至少需要一项服务内容");
        }
        List<Item> items = new ArrayList<>();
        Set<String> serviceIds = new HashSet<>();
        for (M4Requests.ItemInput item : input.items()) {
            if (item == null || item.serviceId() == null || item.serviceId().isBlank()
                    || item.serviceId().trim().length() > 32) {
                throw M4Error.INVALID_TERMS.exception("服务项目标识不合法");
            }
            String serviceId = item.serviceId().trim();
            if (item.minutes() == null || item.minutes() < 1 || item.minutes() > 1439) {
                throw M4Error.INVALID_TERMS.exception("服务分钟须为 1-1439");
            }
            if (!serviceIds.add(serviceId)) {
                throw M4Error.INVALID_TERMS.exception("服务项目不得重复：" + serviceId);
            }
            items.add(new Item(serviceId, item.minutes()));
        }
        items.sort(Comparator.comparing(Item::serviceId));
        long totalMinutes = items.stream().mapToLong(Item::minutes).sum();
        long windowMinutes = Duration.between(start, end).toMinutes();
        if (totalMinutes != windowMinutes) {
            throw M4Error.INVALID_TERMS.exception("服务分钟合计须等于服务窗口时长");
        }

        BigDecimal salary = input.monthlySalary();
        if (!Money.isValid(salary)) {
            throw M4Error.INVALID_TERMS.exception("月薪须为非负数且最多两位小数");
        }
        return new PlanTerms(frequency, weekdayList, monthDay, start, end, List.copyOf(items), Money.stored(salary));
    }

    /** 校验所有服务项目存在且上架，劳务人员具备全部服务技能。 */
    public void validateCatalogAndSkills(M1PlatformFacade platform, String workerId, PlanTerms terms) {
        Set<String> workerSkills = new HashSet<>(platform.listWorkerSkillIds(workerId));
        for (Item item : terms.items()) {
            ServiceItemDto service = platform.findServiceById(item.serviceId())
                    .orElseThrow(() -> M4Error.INVALID_TERMS.exception("服务项目不存在：" + item.serviceId()));
            if (!service.isActive()) {
                throw M4Error.INVALID_TERMS.exception("服务项目已下架：" + item.serviceId());
            }
            if (!workerSkills.contains(item.serviceId())) {
                throw M4Error.INVALID_TERMS.exception("劳务人员不具备服务技能：" + item.serviceId());
            }
        }
    }

    /** 写入某一条款版本的周规则与服务分钟明细。 */
    public void insertRules(String planId, PlanTerms terms) {
        if (terms.weekly()) {
            for (Integer day : terms.weekdays()) {
                weekdays.insertWeekday(planId, day);
            }
        }
        for (Item item : terms.items()) {
            M4ContractServiceEntity row = new M4ContractServiceEntity();
            row.planId = planId;
            row.serviceId = item.serviceId();
            row.minutes = item.minutes();
            planServices.insertRow(row);
        }
    }

    /** 从持久化版本还原条款。 */
    public PlanTerms loadTerms(M4RecurringPlanEntity plan) {
        List<Integer> days = plan.frequency.equals("WEEKLY") ? weekdays.selectWeekdays(plan.planId) : null;
        List<Item> items = planServices.selectByPlan(plan.planId).stream()
                .map(row -> new Item(row.serviceId, row.minutes))
                .sorted(Comparator.comparing(Item::serviceId))
                .toList();
        return new PlanTerms(plan.frequency, days, plan.monthDay, plan.startTime, plan.endTime,
                items, plan.monthlySalary);
    }

    public boolean sameTerms(PlanTerms left, PlanTerms right) {
        if (left == null || right == null) {
            return false;
        }
        boolean weeklySame = left.weekly() == right.weekly();
        boolean daysSame = !left.weekly() || (left.weekdays() != null && left.weekdays().equals(right.weekdays()));
        boolean monthSame = left.weekly() || (left.monthDay() != null && left.monthDay().equals(right.monthDay()));
        return weeklySame && daysSame && monthSame
                && left.startTime().equals(right.startTime())
                && left.endTime().equals(right.endTime())
                && left.items().equals(right.items())
                && left.monthlySalary().compareTo(right.monthlySalary()) == 0;
    }
}
