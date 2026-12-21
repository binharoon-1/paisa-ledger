package org.personalfinance.ledger

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportingTest {
    @Test fun financialAndCalendarYearsHaveIndependentBoundaries() {
        val july = LocalDate.parse("2027-07-31")
        val august = july.plusDays(1)
        val fiscal = reportPeriod(PeriodMode.FISCAL, july, july, 8)
        assertEquals("2026-08-01 to 2027-07-31", fiscal.label)
        assertFalse(fiscal.includes(august.toString()))
        assertTrue(reportPeriod(PeriodMode.FISCAL, august, august, 8).includes(august.toString()))
        val calendar = reportPeriod(PeriodMode.CALENDAR, july, july, 8)
        assertTrue(calendar.includes("2027-12-31"))
        assertFalse(calendar.includes("2028-01-01"))
        assertEquals("2027-07-01 to 2028-06-30", reportPeriod(PeriodMode.FISCAL, july, july, 7).label)
    }

    @Test fun leapDayAndCustomEndAreIncluded() {
        val leapDay = LocalDate.parse("2028-02-29")
        val month = reportPeriod(PeriodMode.MONTH, leapDay, leapDay, 8)
        assertTrue(month.includes(leapDay.toString()))
        assertFalse(month.includes("2028-03-01"))
        assertEquals("2028-02-29 to 2028-02-29", reportPeriod(PeriodMode.CUSTOM, leapDay, leapDay, 8).label)
    }
    @Test fun homePeriodsUseCalendarDatesAndAllTimeCoversTheLedger() {
        val today = LocalDate.parse("2027-03-17")
        val cutover = LocalDate.parse("2027-01-01")
        val latest = LocalDate.parse("2027-04-01")
        assertEquals("2027-03-17 to 2027-03-17", HomePeriod.TODAY.resolve(today, cutover, latest).label)
        assertEquals("2027-03-01 to 2027-03-31", HomePeriod.MONTH.resolve(today, cutover, latest).label)
        assertEquals("2027-01-01 to 2027-12-31", HomePeriod.YEAR.resolve(today, cutover, latest).label)
        assertEquals("2027-01-01 to 2027-04-01", HomePeriod.ALL.resolve(today, cutover, latest).label)
    }

    @Test fun sparklinesBucketByHourDayAndMonth() {
        val date = LocalDate.parse("2027-03-17")
        val postedAt = java.time.Instant.parse("2027-03-17T08:20:00Z").toEpochMilli()
        val income = ReportPosting(1, date.toString(), "INCOME", "", "cash", "ACCOUNT", "Cash", "", 1200, createdAt = postedAt)
        val expense = income.copy(id = 2, kind = "EXPENSE", amount = -450)
        val rows = listOf(income, expense, income.copy(bucketKind = "INCOME", amount = -1200))
        val utc = java.time.ZoneOffset.UTC
        fun trend(mode: HomePeriod) = homeTrends(rows, mode, mode.resolve(date, date, date), utc)
        assertEquals(1200.toBigInteger(), trend(HomePeriod.TODAY).income[8])
        assertEquals(450.toBigInteger(), trend(HomePeriod.MONTH).expenses[16])
        assertEquals(1200.toBigInteger(), trend(HomePeriod.YEAR).income[2])
        assertEquals(450.toBigInteger(), trend(HomePeriod.ALL).expenses.single())
    }

    @Test fun dashboardAmountsAgreeWithReportsAcrossPeriods() {
        val date = LocalDate.parse("2026-12-21")
        val cutover = date.minusYears(4)
        val cash = ReportPosting(1, date.toString(), "INCOME", "", "cash", "ACCOUNT", "Cash", "Salary", 123456)
        val rows = listOf(cash, cash.copy(kind = "EXPENSE", category = "Rent", amount = -5200),
            cash.copy(kind = "TRANSFER"), cash.copy(bucketKind = "INCOME", amount = -123456),
            cash.copy(date = cutover.toString(), amount = 200))
        for (selection in HomePeriod.entries) {
            val key = DashboardRequest(selection, cutover, date)
            val period = selection.resolve(date, cutover, date)
            val data = summarizeCashFlow(key, period, rows)
            val report = totals(rows, period)
            assertEquals(report.income, data.income)
            assertEquals(report.expense, data.expenses)
            assertEquals("Rent", data.leaders.getValue("EXPENSE").single().label)
        }
    }
}
