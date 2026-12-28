package com.gds.movil

import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import retrofit2.HttpException
import java.util.UUID

/** Run via tools/app04.py with a temporary Django database and local TLS certificate. */
class App04Test {
    @Test fun serviceAndExpenses() {
        val port = System.getenv("APP04_PORT")
        assumeTrue(port != null)
        val previous = System.getProperty("javax.net.ssl.trustStore")
        System.setProperty("javax.net.ssl.trustStore", requireNotNull(System.getenv("APP04_STORE")))
        try {
            runBlocking { validate(api("https://127.0.0.1:${requireNotNull(port).toInt()}")) }
        } finally {
            if (previous == null) System.clearProperty("javax.net.ssl.trustStore")
            else System.setProperty("javax.net.ssl.trustStore", previous)
        }
    }

    private suspend fun validate(client: Api) {
        val password = requireNotNull(System.getenv("APP04_PASSWORD"))
        suspend fun bearer(user: String) = "Bearer " + client.login(Login(user, password)).access_token
        val admin = bearer("admin04")
        val tech = bearer("tech04")
        val release = client.latest(tech)
        release.validate()
        check(release.code == BuildConfig.VERSION_CODE && release.version == BuildConfig.VERSION_NAME)
        check(!release.required && release.minimum == 0 && release.code > 14)
        check(release.copy(minimum = release.code).required.not())
        check(release.copy(code = release.code + 1, minimum = release.code + 1).required)
        suspend fun menu(id: Long) = client.operations09(admin, "reportes", id)
        fun OpMenu09.fields(action: String) = actions.single { it.key == action }.fields.associateBy { it.key }
        suspend fun submit(id: Long, action: String, fields: Map<String, String>): Long {
            val command = OpRequest09(action, menu(id).version, UUID.randomUUID().toString(), fields)
            val result = client.execute09(admin, "reportes", id, command)
            check(result.status == "ok" && result.id > 0)
            return result.id
        }
        val create = menu(0).fields("crear")
        val car = create.getValue("vehicle_id").options.single { "TEST04" in it.label }.value
        val drivers = create.getValue("conductor_id").options
        val driver = drivers.single { "tech04" in it.label }.value
        val id = submit(0, "crear", mapOf(
            "cliente" to "Validación APP-04", "tecnico" to driver, "fecha" to "2030-05-10",
            "inicio" to "09:00", "fin" to "11:00", "vehicle_id" to car, "conductor_id" to driver
        ))
        val edit = "a11_report_edit"
        val other = submit(0, "crear", mapOf("cliente" to "Sin transporte"))
        val optional = menu(other).fields(edit)
        check(optional.getValue("vehicle_id").value.isEmpty())
        check(optional.keys.none { it.startsWith("conductor_id_") })
        val fields = menu(id).fields(edit).mapValues { it.value.value }
        val key = fields.keys.single { it.startsWith("conductor_id_") }
        check(fields[key] == driver && fields["vehicle_id"] == car)
        val replacement = drivers.single { "admin04" in it.label }.value
        submit(id, edit, fields + (key to replacement))
        check(menu(id).fields(edit).getValue(key).value == replacement)

        val page = client.parquePreview(admin, id, "0")
        check(page.trips.size == 5)
        val cursor = requireNotNull(page.next_cursor)
        val trip = client.parquePreview(admin, id, cursor).trips.single()
        check(trip.plates == "TEST04" && trip.expenses.size == 2)
        val expense = trip.expenses.single { it.amount == "69.00" }
        val payload = ParqueSelection(trip.id, mapOf(requireNotNull(expense.external_id) to requireNotNull(expense.signature)))
        suspend fun rejected(status: Int, call: suspend () -> Unit) {
            val error = runCatching { call() }.exceptionOrNull()
            check(error is HttpException && error.code() == status) { "Expected HTTP $status, got $error" }
        }
        rejected(403) { client.parquePreview(tech, id, "0") }
        rejected(403) { client.importParque(tech, id, payload) }
        rejected(400) { client.importParque(admin, other, payload) }
        rejected(400) { client.importParque(admin, id, payload.copy(receipt = trip.id - 1)) }
        check(client.adminExpenses11(admin, id)["count"].asInt == 0)
        check(client.importParque(admin, id, payload) == ParqueImportResult(1, 0))
        check(client.importParque(admin, id, payload) == ParqueImportResult(0, 1))
        val updated = client.parquePreview(admin, id, cursor).trips.single().expenses
        check(updated.single { it.imported_report_id == id }.signature == null)
        check(updated.single { it.imported_report_id == null }.signature != null)
        val summary = client.adminExpenses11(admin, id)
        check(summary["count"].asInt == 1 && summary["total"].asBigDecimal.compareTo(69.toBigDecimal()) == 0)
    }
}
