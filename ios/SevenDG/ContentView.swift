import Foundation
import SwiftUI

private let apiBaseURL = URL(string: "https://grades.example.invalid/api")!
private let sourceURL = URL(string: "https://github.com/oddoov/7day_grades")!
private let questionSubjectOptions = ["语文", "数学", "英语", "物理", "化学", "生物", "政治", "历史", "地理"]

enum UserRole: String, Codable {
    case admin = "ADMIN"
    case director = "DIRECTOR"
    case teacher = "TEACHER"
    case student = "STUDENT"
    case parent = "PARENT"

    var title: String {
        switch self {
        case .admin: "管理员"
        case .director: "主任"
        case .teacher: "老师"
        case .student: "学生"
        case .parent: "家长"
        }
    }

    var canSwitchClass: Bool {
        self == .admin || self == .director
    }

    var canSyncScores: Bool {
        self == .admin || self == .director || self == .teacher
    }

    var canQueryQuestionScores: Bool {
        self == .admin || self == .director || self == .teacher
    }

    var canManageGroups: Bool {
        self == .admin || self == .director || self == .teacher
    }

    var canManageDiscipline: Bool {
        self == .admin || self == .director || self == .teacher
    }
}

struct LoginResponse: Codable {
    let accessToken: String
    let username: String
    let displayName: String
    var role: UserRole
    var featurePermissions: [String]?
    let studentId: Int?
    let studentCode: String?
    let classCode: String?
    let className: String?
    let expiresInMinutes: Int

    func hasFeature(_ code: String) -> Bool {
        if role == .admin { return true }
        let allowed = FeatureOption.available(for: role).map(\.id)
        return allowed.contains(code) && (featurePermissions ?? allowed.filter { $0 != "GRADE_PUBLISH" }).contains(code)
    }

    var canSyncScores: Bool { hasFeature("SCORE_SYNC") }
    var canQueryQuestionScores: Bool { hasFeature("QUESTION_SCORES") }
    var canManageGroups: Bool { hasFeature("GROUP_ANALYSIS") }
    var canManageDiscipline: Bool { hasFeature("DISCIPLINE_MANAGE") }
    var canAnalyze: Bool { hasFeature("AI_ANALYSIS") }
}

struct FeatureOption: Identifiable {
    let id: String
    let title: String

    static let all: [FeatureOption] = [
        .init(id: "GRADE_VIEW", title: "成绩与进退步查看"),
        .init(id: "DISCIPLINE_VIEW", title: "违纪查看"),
        .init(id: "USER_MANAGE", title: "用户与权限管理"),
        .init(id: "SETTINGS", title: "系统设置"),
        .init(id: "SCORE_SYNC", title: "成绩同步"),
        .init(id: "QUESTION_SCORES", title: "小题分与答题卡"),
        .init(id: "GROUP_ANALYSIS", title: "小组分析与班级对比"),
        .init(id: "AI_ANALYSIS", title: "AI 分析"),
        .init(id: "AI_REVIEW", title: "AI 阅卷"),
        .init(id: "DISCIPLINE_MANAGE", title: "违纪编辑"),
        .init(id: "GRADE_NOTIFY", title: "成绩通知"),
        .init(id: "GRADE_PUBLISH", title: "成绩发布与撤回")
    ]

    static func available(for role: UserRole) -> [FeatureOption] {
        all.filter { role == .admin || ($0.id != "USER_MANAGE" &&
            ([UserRole.teacher, .director].contains(role) || ["GRADE_VIEW", "DISCIPLINE_VIEW"].contains($0.id))) }
    }
}

struct PermissionResponse: Decodable {
    let role: UserRole
    let featurePermissions: [String]
}

struct ManagedUser: Decodable, Identifiable {
    let id: Int
    let username: String
    let displayName: String
    let roleType: UserRole
    let featurePermissions: [String]
}

struct UpdatePermissionsRequest: Encodable { let featurePermissions: [String] }
struct GradePublicationRequest: Encodable { let examId: Int }

struct ExamPublication: Decodable, Identifiable {
    let examId: Int
    let examName: String
    let published: Bool
    let publishedByName: String?
    let publishedAt: String?
    var id: Int { examId }
}

struct GradeExamOption: Identifiable {
    let id: Int
    let name: String
}

struct LoginRequest: Encodable {
    let username: String
    let password: String
}

struct ClassOption: Codable, Identifiable, Hashable {
    let id: Int
    let gradeName: String?
    let classCode: String
    let className: String

    var label: String {
        "\(className) (\(classCode))"
    }
}

struct ScoreItem: Codable, Identifiable, Hashable {
    let examId: Int?
    let examName: String
    let examDate: String?
    let gradeName: String?
    let classCode: String?
    let className: String
    let studentCode: String
    let studentName: String
    let chinese: Double?
    let math: Double?
    let english: Double?
    let physics: Double?
    let chemistry: Double?
    let biology: Double?
    let history: Double?
    let politics: Double?
    let geography: Double?
    let total: Double?
    let classRank: Int?
    let gradeRank: Int?

    var id: String {
        "\(examId ?? 0)-\(examName)-\(studentCode)-\(studentName)"
    }
}

struct GroupAnalysisResponse: Codable {
    let className: String
    let examName: String
    let groups: [GroupPerformance]
}

struct GroupPerformance: Codable, Identifiable, Hashable {
    let groupName: String
    let memberCount: Int?
    let memberNames: [String]?
    let averageTotal: Double?
    let averageChinese: Double?
    let averageMath: Double?
    let averageEnglish: Double?
    let averagePhysics: Double?
    let averageChemistry: Double?
    let averageBiology: Double?
    let averageHistory: Double?
    let averagePolitics: Double?
    let averageGeography: Double?
    let strengthSubjects: [String]?
    let weakSubjects: [String]?
    let analysisSummary: String?
    let rank: Int?

    var id: String { groupName }
}

struct SevenDaySyncRequest: Encodable {
    let classCode: String
    let recentExamCount: Int
}

struct SevenDayStatusResponse: Codable {
    let configured: Bool
    let baseUrl: String
    let userCodeMasked: String?
    let schoolCode: String?
    let questionScoreOrgCodes: [String]?
}

struct SevenDaySyncResponse: Codable {
    let configured: Bool
    let message: String
    let classCode: String?
    let requestedExamCount: Int?
    let syncedExamCount: Int?
    let upsertedScoreCount: Int?
    let examNames: [String]
}

struct SevenDaySyncTask: Decodable {
    let id: Int
    let status: String
    let message: String?
    let result: SevenDaySyncResponse?
}

struct SevenDayQuestionScoreRequest: Encodable {
    let examName: String
    let studentName: String
    let examRuCode: String
    let examGuid: String
    let ruleGuid: String
    let classCode: String
    let orgCodes: [String]
    let km: String
    let startTime: String
    let endTime: String
    let pageIndex: Int
    let pageSize: Int
    let orderBy: String
}

struct SevenDayQuestionScoreResponse: Decodable {
    let configured: Bool
    let message: String
    let examName: String?
    let studentName: String?
    let examRuCode: String?
    let examGuid: String?
    let ruleGuid: String?
    let classCode: String?
    let orgCodes: [String]?
    let km: String?
    let pageIndex: Int?
    let pageSize: Int?
    let rowCount: Int?
    let total: Int?
    let rows: [[String: JSONValue]]?
    let rateAnalysis: SmallQuestionRateAnalysis?
}

struct SevenDayPaperQueryRequest: Encodable {
    let examName: String
    let studentName: String
    let studentCode: String
    let examRuCode: String
    let examGuid: String
    let ruleGuid: String
    let classCode: String
    let orgCodes: [String]
    let km: String
    let startTime: String
    let endTime: String
}

struct SevenDayPaperQueryResponse: Decodable {
    let configured: Bool
    let message: String
    let examName: String?
    let studentName: String?
    let studentCode: String?
    let resolvedStudentCode: String?
    let classCode: String?
    let km: String?
    let examRuCode: String?
    let examGuid: String?
    let ruleGuid: String?
    let imageUrls: [String]?
}

struct SmallQuestionRateAnalysis: Decodable, Hashable {
    let message: String?
    let subject: String?
    let targetColumnTitle: String?
    let classMatched: Bool?
    let questionCount: Int?
    let weakQuestions: [SmallQuestionRateItem]?
}

struct SmallQuestionRateItem: Decodable, Identifiable, Hashable {
    let th: String?
    let no: Int?
    let itemType: String?
    let fullScore: Double?
    let schoolRate: Double?
    let targetAvg: Double?
    let targetRate: Double?
    let rateGap: Double?
    let level: String?
    let tone: String?
    let analysis: String?

    var id: String { "\(th ?? "")-\(no ?? 0)-\(targetRate ?? -1)" }
}

struct AiAnalysisRequest: Encodable {
    let scope: String
    let examName: String
    let classCode: String
    let studentCode: String
    let studentName: String
    let questionSubject: String
    let includeQuestionScores: Bool
    let answerSheetNotes: [String: String]
    let teacherFocus: String
}

struct AiAnalysisOptions: Decodable {
    let classes: [ClassOption]
    let examNames: [String]
    let students: [AiStudentOption]
    let subjects: [String]
}

struct AiStudentOption: Decodable, Identifiable, Hashable {
    let id: Int?
    let studentCode: String
    let studentName: String
    let classCode: String
    let className: String

    var label: String { "\(studentName) / \(studentCode)" }
}

enum DisciplineLevel: String, Codable, CaseIterable, Identifiable {
    case minor = "MINOR"
    case normal = "NORMAL"
    case serious = "SERIOUS"
    case major = "MAJOR"

    var id: String { rawValue }
    var title: String {
        switch self {
        case .minor: "轻微违纪"
        case .normal: "一般违纪"
        case .serious: "严重违纪"
        case .major: "重大违纪"
        }
    }
    var defaultScore: Double {
        switch self {
        case .minor: 1
        case .normal: 2
        case .serious: 5
        case .major: 10
        }
    }
}

struct DisciplineRecord: Decodable, Identifiable, Hashable {
    let id: Int
    let studentId: Int
    let studentCode: String?
    let studentName: String
    let classCode: String?
    let className: String
    let level: DisciplineLevel
    let levelText: String
    let content: String
    let deductScore: Double
    let recordedByName: String
    let occurredAt: String?
    let createdAt: String?
}

struct DisciplineRanking: Decodable, Identifiable, Hashable {
    let studentId: Int
    let studentCode: String?
    let studentName: String
    let classCode: String?
    let className: String
    let totalDeductScore: Double
    let recordCount: Int
    let latestOccurredAt: String?

    var id: Int { studentId }
}

struct DisciplineNotice: Decodable, Identifiable, Hashable {
    let id: Int
    let recordId: Int
    let studentId: Int?
    let studentName: String?
    let className: String?
    let title: String
    let message: String
    let createdAt: String?
}

struct DisciplineOverview: Decodable {
    let records: [DisciplineRecord]
    let rankings: [DisciplineRanking]
    let notifications: [DisciplineNotice]
}

struct CreateDisciplineRecordRequest: Encodable {
    let studentId: Int
    let level: DisciplineLevel
    let content: String
    let deductScore: Double
}

struct AiAnalysisResponse: Decodable {
    let configured: Bool
    let message: String
    let providerName: String?
    let modelName: String?
    let scope: String
    let examName: String
    let classCode: String
    let className: String
    let studentCode: String?
    let studentName: String?
    let markdown: String
    let evidence: AiEvidence
}

struct AiEvidence: Decodable {
    let studentCount: Int?
    let classTotalAverage: Double?
    let schoolTotalAverage: Double?
    let classWeakSubjects: [String]?
    let selectedStudent: AiScoreEvidence?
    let selectedStudentWeakSubjects: [String]?
    let subjectStats: [AiSubjectStat]?
    let subjectEvaluations: [AiSubjectEvaluation]?
    let questionScores: AiQuestionScoreEvidence?
    let answerSheets: [AiAnswerSheetEvidence]?
    let dataWarnings: [String]?
}

struct AiScoreEvidence: Decodable, Hashable {
    let studentCode: String
    let studentName: String
    let className: String
    let total: Double?
    let classRank: Int?
    let schoolRank: Int?
    let subjectScores: [String: Double?]?
    let subjectClassRanks: [String: Int?]?
    let subjectSchoolRanks: [String: Int?]?
}

struct AiSubjectStat: Decodable, Identifiable, Hashable {
    let key: String
    let label: String
    let average: Double?
    let schoolAverage: Double?
    let min: Double?
    let max: Double?
    let validCount: Int?

    var id: String { key }
}

struct AiSubjectEvaluation: Decodable, Identifiable, Hashable {
    let key: String
    let label: String
    let tone: String?
    let level: String
    let metricLabel: String
    let metricValue: String
    let compareText: String
    let rankText: String
    let evaluation: String
    let action: String
    let focus: Bool

    var id: String { key }
}

struct AiQuestionScoreEvidence: Decodable {
    let subject: String?
    let weakQuestions: [AiQuestionWeakness]?
    let rateAnalysis: SmallQuestionRateAnalysis?
}

struct AiQuestionWeakness: Decodable, Identifiable, Hashable {
    let no: Int
    let type: String?
    let averageScore: Double?
    let fullScore: Double?
    let averageRate: Double?
    let validCount: Int?

    var id: Int { no }
}

struct AiAnswerSheetEvidence: Decodable, Identifiable, Hashable {
    let subject: String
    let imageUrls: [String]
    let note: String?
    let aiVisionSummary: String?
    let aiVisionStatus: String?

    var id: String { subject }
}

enum JSONValue: Codable, Hashable {
    case string(String)
    case number(Double)
    case bool(Bool)
    case object([String: JSONValue])
    case array([JSONValue])
    case null

    init(from decoder: Decoder) throws {
        let container = try decoder.singleValueContainer()
        if container.decodeNil() {
            self = .null
        } else if let value = try? container.decode(Bool.self) {
            self = .bool(value)
        } else if let value = try? container.decode(Double.self) {
            self = .number(value)
        } else if let value = try? container.decode(String.self) {
            self = .string(value)
        } else if let value = try? container.decode([JSONValue].self) {
            self = .array(value)
        } else {
            self = .object(try container.decode([String: JSONValue].self))
        }
    }

    func encode(to encoder: Encoder) throws {
        var container = encoder.singleValueContainer()
        switch self {
        case .string(let value):
            try container.encode(value)
        case .number(let value):
            try container.encode(value)
        case .bool(let value):
            try container.encode(value)
        case .object(let value):
            try container.encode(value)
        case .array(let value):
            try container.encode(value)
        case .null:
            try container.encodeNil()
        }
    }
}

enum AppTab: String, CaseIterable, Identifiable {
    case overview
    case grades
    case questionScores
    case aiAnalysis
    case groups
    case discipline
    case sync
    case account

    var id: String { rawValue }

    var title: String {
        switch self {
        case .overview: "总览"
        case .grades: "成绩"
        case .questionScores: "小题分"
        case .aiAnalysis: "AI分析"
        case .groups: "小组"
        case .discipline: "违纪"
        case .sync: "同步"
        case .account: "账号"
        }
    }

    var symbol: String {
        switch self {
        case .overview: "chart.bar.xaxis"
        case .grades: "list.bullet.rectangle"
        case .questionScores: "checklist"
        case .aiAnalysis: "sparkles"
        case .groups: "person.3.sequence"
        case .discipline: "exclamationmark.triangle"
        case .sync: "arrow.triangle.2.circlepath"
        case .account: "person.crop.circle"
        }
    }
}

@MainActor
final class AppSession: ObservableObject {
    @Published private(set) var profile: LoginResponse?
    @Published var isWorking = false
    @Published var authError: String?

    private let tokenKey = "SevenDG.authToken"
    private let profileKey = "SevenDG.profile"

    var token: String? {
        profile?.accessToken
    }

    var isAuthenticated: Bool {
        profile != nil
    }

    init() {
        guard let data = UserDefaults.standard.data(forKey: profileKey),
              let savedProfile = try? JSONDecoder().decode(LoginResponse.self, from: data)
        else {
            return
        }
        profile = savedProfile
    }

    func login(username: String, password: String) async {
        isWorking = true
        authError = nil
        defer { isWorking = false }
        do {
            let request = LoginRequest(username: username, password: password)
            let response: LoginResponse = try await APIClient.shared.post("/auth/login", body: request, token: nil)
            profile = response
            if let encoded = try? JSONEncoder().encode(response) {
                UserDefaults.standard.set(encoded, forKey: profileKey)
            }
        } catch {
            authError = error.localizedDescription
        }
    }

    func logout() {
        profile = nil
        authError = nil
        UserDefaults.standard.removeObject(forKey: tokenKey)
        UserDefaults.standard.removeObject(forKey: profileKey)
    }

    func refreshPermissions() async {
        guard let token else { return }
        do {
            let result: PermissionResponse = try await APIClient.shared.get("/auth/permissions", token: token)
            guard self.token == token else { return }
            profile?.role = result.role
            profile?.featurePermissions = result.featurePermissions
            if let profile, let encoded = try? JSONEncoder().encode(profile) {
                UserDefaults.standard.set(encoded, forKey: profileKey)
            }
        } catch {
            // Fail closed until a new permission refresh succeeds.
            guard self.token == token else { return }
            profile?.featurePermissions = []
            authError = error.localizedDescription
        }
    }
}

struct APIClient {
    static let shared = APIClient()

    private let decoder: JSONDecoder = {
        let decoder = JSONDecoder()
        return decoder
    }()

    func get<T: Decodable>(_ path: String, token: String?) async throws -> T {
        try await request(path, method: "GET", body: Optional<Data>.none, token: token)
    }

    func post<T: Decodable, Body: Encodable>(_ path: String, body: Body, token: String?) async throws -> T {
        let data = try JSONEncoder().encode(body)
        return try await request(path, method: "POST", body: data, token: token)
    }

    func put<T: Decodable, Body: Encodable>(_ path: String, body: Body, token: String?) async throws -> T {
        try await request(path, method: "PUT", body: JSONEncoder().encode(body), token: token)
    }

    func delete<T: Decodable>(_ path: String, token: String?) async throws -> T {
        try await request(path, method: "DELETE", body: nil, token: token)
    }

    private func request<T: Decodable>(_ path: String, method: String, body: Data?, token: String?) async throws -> T {
        guard let url = URL(string: apiBaseURL.absoluteString + path) else {
            throw URLError(.badURL)
        }
        var request = URLRequest(url: url)
        request.httpMethod = method
        if path.hasPrefix("/settings/seven-day-sync-tasks") { request.timeoutInterval = 15 }
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        if let token {
            request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        request.httpBody = body

        let (data, response) = try await URLSession.shared.data(for: request)
        guard let http = response as? HTTPURLResponse else {
            throw URLError(.badServerResponse)
        }
        guard (200..<300).contains(http.statusCode) else {
            let message = String(data: data, encoding: .utf8)
            throw APIError.server(message?.isEmpty == false ? message! : "请求失败：\(http.statusCode)")
        }
        return try decoder.decode(T.self, from: data)
    }
}

enum APIError: LocalizedError {
    case server(String)

    var errorDescription: String? {
        switch self {
        case .server(let message): message
        }
    }
}

struct ContentView: View {
    @StateObject private var session = AppSession()

    var body: some View {
        Group {
            if session.isAuthenticated {
                AppShell()
                    .environmentObject(session)
            } else {
                LoginScreen()
                    .environmentObject(session)
            }
        }
        .tint(.blue)
    }
}

struct LoginScreen: View {
    @EnvironmentObject private var session: AppSession
    @State private var username = ""
    @State private var password = ""

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 22) {
                    VStack(alignment: .leading, spacing: 10) {
                        Text("FUTSU")
                            .font(.system(size: 46, weight: .bold, design: .rounded))
                        Text("7DG 成绩平台")
                            .font(.title2.weight(.semibold))
                            .foregroundStyle(.secondary)
                        Text("使用你的 7DG 账号登录。")
                            .foregroundStyle(.secondary)
                    }

                    VStack(spacing: 14) {
                        TextField("用户名", text: $username)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .textContentType(.username)
                            .padding(14)
                            .background(.background, in: RoundedRectangle(cornerRadius: 14, style: .continuous))

                        SecureField("密码", text: $password)
                            .textContentType(.password)
                            .padding(14)
                            .background(.background, in: RoundedRectangle(cornerRadius: 14, style: .continuous))

                        if let authError = session.authError {
                            Text(authError)
                                .font(.footnote)
                                .foregroundStyle(.red)
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }

                        Button {
                            Task {
                                await session.login(username: username, password: password)
                            }
                        } label: {
                            HStack {
                                if session.isWorking {
                                    ProgressView()
                                }
                                Text(session.isWorking ? "登录中..." : "登录系统")
                            }
                            .frame(maxWidth: .infinity)
                        }
                        .buttonStyle(.borderedProminent)
                        .controlSize(.large)
                        .disabled(username.isEmpty || password.isEmpty || session.isWorking)
                    }
                    .padding(18)
                    .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
                    Link("查看源码 · AGPL-3.0", destination: sourceURL)
                        .font(.footnote)
                        .frame(maxWidth: .infinity)
                }
                .padding(22)
            }
            .background(AppBackground())
            .navigationTitle("登录")
        }
    }
}

struct AppShell: View {
    @EnvironmentObject private var session: AppSession
    @Environment(\.scenePhase) private var scenePhase
    @State private var selectedTab = AppTab.overview

    private var visibleTabs: [AppTab] {
        AppTab.allCases.filter { tab in
            let feature: String?
            switch tab {
            case .grades: feature = "GRADE_VIEW"
            case .questionScores: feature = "QUESTION_SCORES"
            case .aiAnalysis: feature = "AI_ANALYSIS"
            case .groups: feature = "GROUP_ANALYSIS"
            case .discipline: feature = "DISCIPLINE_VIEW"
            case .sync: feature = "SCORE_SYNC"
            default: feature = nil
            }
            return feature.map { session.profile?.hasFeature($0) == true } ?? true
        }
    }

    var body: some View {
        TabView(selection: $selectedTab) {
            ForEach(visibleTabs) { tab in
                NavigationStack {
                    tabContent(tab)
                        .navigationTitle(tab.title)
                        .navigationBarTitleDisplayMode(tab == .overview ? .large : .inline)
                }
                .tabItem {
                    Label(tab.title, systemImage: tab.symbol)
                }
                .tag(tab)
            }
        }
        .task { await session.refreshPermissions() }
        .onChange(of: selectedTab) { _, _ in Task { await session.refreshPermissions() } }
        .onChange(of: scenePhase) { _, value in
            if value == .active { Task { await session.refreshPermissions() } }
        }
        .onChange(of: visibleTabs) { _, tabs in
            if !tabs.contains(selectedTab) { selectedTab = .overview }
        }
    }

    @ViewBuilder
    private func tabContent(_ tab: AppTab) -> some View {
        switch tab {
        case .overview:
            OverviewScreen()
        case .grades:
            GradesScreen()
        case .questionScores:
            QuestionScoresScreen()
        case .aiAnalysis:
            AiAnalysisScreen()
        case .groups:
            GroupsScreen()
        case .discipline:
            DisciplineScreen()
        case .sync:
            SyncScreen()
        case .account:
            AccountScreen()
        }
    }
}

struct OverviewScreen: View {
    @EnvironmentObject private var session: AppSession

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                VStack(alignment: .leading, spacing: 12) {
                    Text("你好，\(session.profile?.displayName ?? "同学")")
                        .font(.largeTitle.bold())
                    Text("当前角色：\(session.profile?.role.title ?? "-")")
                        .foregroundStyle(.secondary)
                    Text("成绩、班级、小组和七天同步都由 iOS 原生页面直接请求后端接口。")
                        .foregroundStyle(.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
                .padding(22)
                .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 24, style: .continuous))

                LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 12) {
                    StatTile(title: "成绩", value: "原生", symbol: "list.bullet.rectangle")
                    StatTile(title: "班级", value: session.profile?.role.canSwitchClass == true ? "可切换" : "固定", symbol: "building.2")
                    StatTile(title: "小组", value: session.profile?.canManageGroups == true ? "可用" : "只读", symbol: "person.3.sequence")
                    StatTile(title: "小题分", value: session.profile?.canQueryQuestionScores == true ? "可查" : "无权限", symbol: "checklist")
                }

                VStack(spacing: 10) {
                    FeatureRow(title: "主任全年级视图", detail: "主任账号可切换班级查看成绩和小组分析。", symbol: "chart.line.uptrend.xyaxis")
                    FeatureRow(title: "七天成绩同步", detail: "移动端同步按钮直接调用后端同步接口。", symbol: "arrow.down.doc")
                    FeatureRow(title: "小题分查询", detail: "iOS 原生页面直接查询七天小题分接口。", symbol: "checklist")
                    FeatureRow(title: "移动端适配", detail: "不依赖网页布局，使用 SwiftUI List、Picker 和搜索。", symbol: "iphone")
                }
            }
            .padding(20)
        }
        .background(AppBackground())
    }
}

struct GradesScreen: View {
    @EnvironmentObject private var session: AppSession
    @State private var classes: [ClassOption] = []
    @State private var selectedClassCode = ""
    @State private var exams: [GradeExamOption] = []
    @State private var selectedExamId = 0
    @State private var publications: [ExamPublication] = []
    @State private var pendingPublication: ExamPublication?
    @State private var confirmingPublication = false
    @State private var publicationBusy = false
    @State private var publicationMessage: String?
    @State private var scores: [ScoreItem] = []
    @State private var searchText = ""
    @State private var isLoading = false
    @State private var errorMessage: String?

    private var profile: LoginResponse? { session.profile }
    private var selectedExam: String { exams.first { $0.id == selectedExamId }?.name ?? "" }
    private var selectedPublication: ExamPublication? { publications.first { $0.examId == selectedExamId } }

    private var visibleScores: [ScoreItem] {
        let keyword = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !keyword.isEmpty else { return scores }
        return scores.filter {
            $0.studentName.contains(keyword) ||
            $0.studentCode.contains(keyword) ||
            $0.className.contains(keyword)
        }
    }

    var body: some View {
        List {
            filtersSection
            if profile?.role == .admin || profile?.role == .director || profile?.role == .teacher {
                Section("成绩可见发布") {
                    LabeledContent("状态", value: selectedPublication.map { $0.published ? "已发布" : "未发布" } ?? "暂无成绩")
                    if let publication = selectedPublication {
                        if publication.published, let name = publication.publishedByName {
                            Text("\(name) · \(publication.publishedAt ?? "")").font(.footnote).foregroundStyle(.secondary)
                        }
                        if profile?.hasFeature("GRADE_PUBLISH") == true {
                            Button {
                                pendingPublication = publication
                                confirmingPublication = true
                            } label: {
                                Label(publication.published ? "撤回成绩" : "发布成绩", systemImage: publication.published ? "arrow.uturn.backward" : "paperplane")
                            }
                            .disabled(publicationBusy || isLoading)
                        } else {
                            Text("成绩发布权限需要管理员授权").font(.footnote).foregroundStyle(.secondary)
                        }
                    }
                    if let publicationMessage { Text(publicationMessage).font(.footnote) }
                }
            }
            stateSection
            ForEach(visibleScores) { score in
                ScoreCard(score: score)
                    .listRowInsets(EdgeInsets(top: 8, leading: 16, bottom: 8, trailing: 16))
                    .listRowBackground(Color.clear)
            }
        }
        .listStyle(.plain)
        .searchable(text: $searchText, prompt: "姓名 / 本场考号 / 班级")
        .background(AppBackground())
        .refreshable {
            await reload()
        }
        .task {
            await bootstrap()
        }
        .toolbar {
            Button {
                Task { await reload() }
            } label: {
                Image(systemName: "arrow.clockwise")
            }
        }
        .confirmationDialog("确认成绩发布操作", isPresented: $confirmingPublication, titleVisibility: .visible, presenting: pendingPublication) { publication in
            Button(publication.published ? "撤回成绩" : "发布成绩", role: publication.published ? .destructive : nil) {
                Task { await changePublication(publication) }
            }
        } message: { publication in
            Text("\(publication.examName)\n\(publication.published ? "撤回本场全部班级成绩，已发送的微信通知无法撤回。" : "发布本场全部班级成绩。学生和家长仅能查看绑定学生的成绩。")")
        }
    }

    private var filtersSection: some View {
        Section {
            if profile?.role.canSwitchClass == true {
                Picker("班级", selection: $selectedClassCode) {
                    Text("全部班级").tag("")
                    ForEach(classes) { item in
                        Text(item.label).tag(item.classCode)
                    }
                }
                .onChange(of: selectedClassCode) { _, _ in
                    Task { await reload(resetExam: true) }
                }
            } else if let label = teacherClassLabel {
                LabeledContent("班级", value: label)
            }

            Picker("考试", selection: $selectedExamId) {
                if exams.isEmpty {
                    Text("暂无考试").tag(0)
                }
                ForEach(exams) { exam in
                    Text(exam.name).tag(exam.id)
                }
            }
            .disabled(publicationBusy)
            .onChange(of: selectedExamId) { _, _ in
                Task { await loadScores() }
            }
        }
    }

    @ViewBuilder
    private var stateSection: some View {
        if isLoading {
            Section {
                HStack {
                    ProgressView()
                    Text("成绩加载中...")
                        .foregroundStyle(.secondary)
                }
            }
        } else if let errorMessage {
            Section {
                Text(errorMessage)
                    .foregroundStyle(.red)
            }
        } else {
            Section {
                Text("当前显示 \(visibleScores.count) 人，考试 \(selectedExam.isEmpty ? "未选择" : selectedExam)")
                    .foregroundStyle(.secondary)
            }
        }
    }

    private var teacherClassLabel: String? {
        guard profile?.role == .teacher else { return nil }
        if let className = profile?.className, let classCode = profile?.classCode {
            return "\(className) (\(classCode))"
        }
        return profile?.className ?? profile?.classCode
    }

    private func bootstrap() async {
        guard classes.isEmpty && scores.isEmpty else { return }
        if profile?.role.canSwitchClass == true {
            await loadClasses()
        }
        await reload(resetExam: true)
    }

    private func reload(resetExam: Bool = false) async {
        isLoading = true
        errorMessage = nil
        await session.refreshPermissions()
        guard profile?.hasFeature("GRADE_VIEW") == true else {
            scores = []; exams = []; publications = []; isLoading = false
            return
        }
        do {
            let allScores: [ScoreItem] = try await APIClient.shared.get(scoresPath(examName: nil), token: session.token)
            var seen = Set<Int>()
            exams = allScores.compactMap { score in
                guard let id = score.examId, seen.insert(id).inserted else { return nil }
                return GradeExamOption(id: id, name: score.examName)
            }.sorted { $0.name > $1.name }
            if resetExam || !exams.contains(where: { $0.id == selectedExamId }) {
                selectedExamId = exams.first?.id ?? 0
            }
            try await loadScoresInternal()
            if profile?.role == .admin || profile?.role == .director || profile?.role == .teacher {
                await loadPublications()
            }
        } catch {
            scores = []
            errorMessage = error.localizedDescription
        }
        isLoading = false
    }

    private func loadScores() async {
        guard !selectedExam.isEmpty else {
            scores = []
            return
        }
        isLoading = true
        errorMessage = nil
        do {
            try await loadScoresInternal()
        } catch {
            scores = []
            errorMessage = error.localizedDescription
        }
        isLoading = false
    }

    private func loadScoresInternal() async throws {
        let examId = selectedExamId
        guard examId != 0 else { scores = []; return }
        let result: [ScoreItem] = try await APIClient.shared.get(scoresPath(examName: selectedExam), token: session.token)
        if selectedExamId == examId { scores = result }
    }

    private func loadPublications() async {
        do {
            publications = try await APIClient.shared.get("/grades/publications", token: session.token)
        } catch {
            publications = []
            publicationMessage = error.localizedDescription
        }
    }

    private func changePublication(_ publication: ExamPublication) async {
        guard !publicationBusy, profile?.hasFeature("GRADE_PUBLISH") == true else { return }
        publicationBusy = true
        defer { publicationBusy = false }
        do {
            if publication.published {
                publications = try await APIClient.shared.delete("/grades/publications/\(publication.examId)", token: session.token)
            } else {
                publications = try await APIClient.shared.post("/grades/publications", body: GradePublicationRequest(examId: publication.examId), token: session.token)
            }
            publicationMessage = publication.published ? "已撤回，学生和家长无法查看本场成绩" : "成绩已发布"
        } catch {
            publicationMessage = error.localizedDescription
            await session.refreshPermissions()
            await loadPublications()
        }
    }

    private func loadClasses() async {
        do {
            classes = try await APIClient.shared.get("/users/classes", token: session.token)
        } catch {
            classes = []
        }
    }

    private func scoresPath(examName: String?) -> String {
        var components = URLComponents()
        components.path = "/grades/scores"
        var query: [URLQueryItem] = []
        if profile?.role == .teacher, let classCode = profile?.classCode {
            query.append(URLQueryItem(name: "classCode", value: classCode))
        } else if profile?.role.canSwitchClass == true, !selectedClassCode.isEmpty {
            query.append(URLQueryItem(name: "classCode", value: selectedClassCode))
        }
        if let examName, !examName.isEmpty {
            query.append(URLQueryItem(name: "examName", value: examName))
            query.append(URLQueryItem(name: "examId", value: String(selectedExamId)))
        }
        components.queryItems = query.isEmpty ? nil : query
        return components.string ?? "/grades/scores"
    }
}

struct GroupsScreen: View {
    @EnvironmentObject private var session: AppSession
    @State private var classes: [ClassOption] = []
    @State private var selectedClassCode = ""
    @State private var exams: [String] = []
    @State private var selectedExam = ""
    @State private var groups: [GroupPerformance] = []
    @State private var isLoading = false
    @State private var errorMessage: String?

    private var profile: LoginResponse? { session.profile }
    private var effectiveClassCode: String {
        if profile?.role == .teacher {
            return profile?.classCode ?? ""
        }
        return selectedClassCode
    }

    var body: some View {
        List {
            if profile?.canManageGroups != true {
                Section {
                    Text("当前角色没有小组分析权限。")
                        .foregroundStyle(.secondary)
                }
            } else {
                Section {
                    if profile?.role.canSwitchClass == true {
                        Picker("班级", selection: $selectedClassCode) {
                            ForEach(classes) { item in
                                Text(item.label).tag(item.classCode)
                            }
                        }
                        .onChange(of: selectedClassCode) { _, _ in
                            Task { await reloadExamsAndGroups() }
                        }
                    } else {
                        LabeledContent("班级", value: profile?.className ?? profile?.classCode ?? "当前班级")
                    }

                    Picker("考试", selection: $selectedExam) {
                        if exams.isEmpty {
                            Text("暂无考试").tag("")
                        }
                        ForEach(exams, id: \.self) { exam in
                            Text(exam).tag(exam)
                        }
                    }
                    .onChange(of: selectedExam) { _, _ in
                        Task { await loadGroups() }
                    }
                }

                if isLoading {
                    Section {
                        HStack {
                            ProgressView()
                            Text("小组分析加载中...")
                                .foregroundStyle(.secondary)
                        }
                    }
                } else if let errorMessage {
                    Section {
                        Text(errorMessage)
                            .foregroundStyle(.red)
                    }
                }

                ForEach(groups) { group in
                    GroupCard(group: group)
                        .listRowInsets(EdgeInsets(top: 8, leading: 16, bottom: 8, trailing: 16))
                        .listRowBackground(Color.clear)
                }
            }
        }
        .listStyle(.plain)
        .background(AppBackground())
        .refreshable {
            await reloadExamsAndGroups()
        }
        .task {
            await bootstrap()
        }
    }

    private func bootstrap() async {
        guard profile?.canManageGroups == true else { return }
        if profile?.role.canSwitchClass == true {
            do {
                classes = try await APIClient.shared.get("/users/classes", token: session.token)
                selectedClassCode = selectedClassCode.isEmpty ? classes.first?.classCode ?? "" : selectedClassCode
            } catch {
                classes = []
            }
        }
        await reloadExamsAndGroups()
    }

    private func reloadExamsAndGroups() async {
        guard !effectiveClassCode.isEmpty else { return }
        isLoading = true
        errorMessage = nil
        do {
            let scores: [ScoreItem] = try await APIClient.shared.get("/grades/scores?classCode=\(effectiveClassCode)", token: session.token)
            exams = Array(Set(scores.map(\.examName))).sorted(by: >)
            if !exams.contains(selectedExam) {
                selectedExam = exams.first ?? ""
            }
            await loadGroups()
        } catch {
            groups = []
            errorMessage = error.localizedDescription
        }
        isLoading = false
    }

    private func loadGroups() async {
        guard !effectiveClassCode.isEmpty, !selectedExam.isEmpty else {
            groups = []
            return
        }
        isLoading = true
        errorMessage = nil
        do {
            let encodedClass = effectiveClassCode.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? effectiveClassCode
            let encodedExam = selectedExam.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? selectedExam
            let response: GroupAnalysisResponse = try await APIClient.shared.get(
                "/group-analysis?classCode=\(encodedClass)&examName=\(encodedExam)",
                token: session.token
            )
            groups = response.groups.sorted { ($0.rank ?? 9999) < ($1.rank ?? 9999) }
        } catch {
            groups = []
            errorMessage = error.localizedDescription
        }
        isLoading = false
    }
}

struct QuestionScoresScreen: View {
    @EnvironmentObject private var session: AppSession
    @State private var classes: [ClassOption] = []
    @State private var exams: [String] = []
    @State private var selectedExam = ""
    @State private var studentName = ""
    @State private var examRuCode = ""
    @State private var examGuid = ""
    @State private var ruleGuid = ""
    @State private var selectedClassCode = ""
    @State private var orgCodesText = ""
    @State private var subjectName = "语文"
    @State private var startTime = "2026-08-01"
    @State private var endTime = "2027-07-31"
    @State private var pageIndex = 1
    @State private var pageSize = 10
    @State private var sortQuestionIndex = 0
    @State private var sortAscending = false
    @State private var showAdvanced = false
    @State private var response: SevenDayQuestionScoreResponse?
    @State private var paperResponse: SevenDayPaperQueryResponse?
    @State private var isLoading = false
    @State private var isPaperLoading = false
    @State private var errorMessage: String?

    private var profile: LoginResponse? { session.profile }
    private var rows: [[String: JSONValue]] { response?.rows ?? [] }
    private var displayRows: [QuestionScoreDisplayRow] {
        rows.enumerated().map { index, row in
            QuestionScoreDisplayRow(row: row, index: index)
        }
    }
    private var maxQuestionCount: Int {
        displayRows.reduce(0) { max($0, $1.questions.count) }
    }
    private var sortedRows: [QuestionScoreDisplayRow] {
        displayRows.sorted { left, right in
            let leftScore = left.score(at: sortQuestionIndex)
            let rightScore = right.score(at: sortQuestionIndex)
            switch (leftScore, rightScore) {
            case (.none, .none):
                return left.sortKey.localizedCompare(right.sortKey) == .orderedAscending
            case (.none, .some):
                return false
            case (.some, .none):
                return true
            case let (.some(leftValue), .some(rightValue)):
                if leftValue != rightValue {
                    return sortAscending ? leftValue < rightValue : leftValue > rightValue
                }
                return left.sortKey.localizedCompare(right.sortKey) == .orderedAscending
            }
        }
    }

    var body: some View {
        List {
            if profile?.canQueryQuestionScores != true {
                Section {
                    Text("当前角色没有小题分查询权限。")
                        .foregroundStyle(.secondary)
                }
            } else {
                Section("查询条件") {
                    if exams.isEmpty {
                        TextField("考试名称", text: $selectedExam)
                            .textInputAutocapitalization(.never)
                    } else {
                        Picker("考试名称", selection: $selectedExam) {
                            ForEach(exams, id: \.self) { exam in
                                Text(exam).tag(exam)
                            }
                        }
                    }
                    if profile?.role.canSwitchClass == true {
                        Picker("班级", selection: $selectedClassCode) {
                            Text("全年级 / 全部").tag("")
                            ForEach(classes) { item in
                                Text(item.label).tag(item.classCode)
                            }
                        }
                        .onChange(of: selectedClassCode) { _, _ in
                            Task { await loadExamOptions() }
                        }
                    } else {
                        LabeledContent("班级", value: profile?.className ?? profile?.classCode ?? "本班")
                    }
                    TextField("姓名", text: $studentName)
                        .textInputAutocapitalization(.never)
                    Picker("科目", selection: $subjectName) {
                        ForEach(questionSubjectOptions, id: \.self) { subject in
                            Text(subject).tag(subject)
                        }
                    }
                    DisclosureGroup("高级参数", isExpanded: $showAdvanced) {
                        Stepper("第 \(pageIndex) 页", value: $pageIndex, in: 1...999)
                        Stepper("每页 \(pageSize) 条", value: $pageSize, in: 1...100)
                        TextField("examRuCode，可留空", text: $examRuCode)
                            .textInputAutocapitalization(.never)
                        TextField("examGuid，可留空自动查找", text: $examGuid)
                            .textInputAutocapitalization(.never)
                        TextField("ruleGuid，可留空自动查找", text: $ruleGuid)
                            .textInputAutocapitalization(.never)
                        if profile?.role.canSwitchClass == true {
                            TextField("OrgCodes", text: $orgCodesText)
                                .textInputAutocapitalization(.never)
                        }
                        TextField("开始日期", text: $startTime)
                        TextField("结束日期", text: $endTime)
                    }
                }

                Section {
                    HStack {
                        Button {
                            Task { await queryQuestionScores() }
                        } label: {
                            HStack {
                                if isLoading {
                                    ProgressView()
                                }
                                Text(isLoading ? "查询中..." : "查询小题分")
                            }
                        }
                        .disabled(isLoading || selectedExam.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)

                        Button {
                            Task { await queryPaperImages(studentName: studentName, studentCode: "") }
                        } label: {
                            HStack {
                                if isPaperLoading {
                                    ProgressView()
                                }
                                Text(isPaperLoading ? "查询答题卡中..." : "查询答题卡")
                            }
                        }
                        .disabled(isPaperLoading || selectedExam.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || studentName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    }
                }

                if let response {
                    Section("结果") {
                        Text(response.message)
                        LabeledContent("返回", value: "\(response.rowCount ?? rows.count) 条")
                        if let total = response.total {
                            LabeledContent("总数", value: "\(total)")
                        }
                        LabeledContent("科目", value: response.km ?? subjectName)
                    }
                }

                if let paperResponse, let imageUrls = paperResponse.imageUrls, !imageUrls.isEmpty {
                    Section("答题卡预览") {
                        Text(paperResponse.studentName ?? studentName)
                            .font(.headline)
                        Text("本场考号 \((paperResponse.resolvedStudentCode ?? paperResponse.studentCode ?? "-")) / \((paperResponse.km ?? subjectName))")
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                        Text(paperResponse.message)
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                        ForEach(imageUrls, id: \.self) { url in
                            if let link = URL(string: url) {
                                Link("查看答题卡", destination: link)
                            }
                        }
                    }
                }

                if let rateAnalysis = response?.rateAnalysis {
                    Section("小题得分率分析") {
                        Text(rateAnalysis.message ?? "已拉取七天小题得分率。")
                            .foregroundStyle(.secondary)
                        LabeledContent("分析列", value: rateAnalysis.targetColumnTitle ?? "全校")
                        LabeledContent("题目数", value: "\(rateAnalysis.questionCount ?? rateAnalysis.weakQuestions?.count ?? 0)")
                        if let weakQuestions = rateAnalysis.weakQuestions, !weakQuestions.isEmpty {
                            ForEach(weakQuestions) { item in
                                SmallQuestionRateCard(item: item, classMatched: rateAnalysis.classMatched == true)
                            }
                        } else {
                            Text("七天暂未返回可排序的得分率题目。")
                                .foregroundStyle(.secondary)
                        }
                    }
                }

                if maxQuestionCount > 0 {
                    Section("单小题分名单排序") {
                        Picker("排序小题", selection: $sortQuestionIndex) {
                            ForEach(0..<maxQuestionCount, id: \.self) { index in
                                Text("第 \(index + 1) 题").tag(index)
                            }
                        }
                        Picker("名单排序", selection: $sortAscending) {
                            Text("高到低").tag(false)
                            Text("低到高").tag(true)
                        }
                        Text("未返回该小题分数的学生会排在后面。")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                }

                if let errorMessage {
                    Section {
                        Text(errorMessage)
                            .foregroundStyle(.red)
                    }
                }

                ForEach(sortedRows) { row in
                    QuestionScoreCard(row: row) {
                        Task { await queryPaperImages(studentName: row.studentName, studentCode: row.studentCode) }
                    }
                        .listRowInsets(EdgeInsets(top: 8, leading: 16, bottom: 8, trailing: 16))
                        .listRowBackground(Color.clear)
                }

                if response != nil && rows.isEmpty && !isLoading {
                    Section {
                        Text("七天接口没有返回可展示的行数据。")
                            .foregroundStyle(.secondary)
                    }
                }
            }
        }
        .listStyle(.plain)
        .background(AppBackground())
        .task {
            await bootstrap()
        }
        .onChange(of: maxQuestionCount) { _, count in
            if sortQuestionIndex >= count {
                sortQuestionIndex = 0
            }
        }
    }

    private func bootstrap() async {
        guard profile?.canQueryQuestionScores == true else { return }
        if profile?.role == .teacher {
            selectedClassCode = profile?.classCode ?? ""
            orgCodesText = ""
        } else {
            do {
                classes = try await APIClient.shared.get("/users/classes", token: session.token)
            } catch {
                classes = []
            }
            // OrgCodes 默认值由后端按当前年级下发，升年级时客户端无需改动。
            if orgCodesText.isEmpty {
                do {
                    let status: SevenDayStatusResponse = try await APIClient.shared.get("/settings/seven-day-status", token: session.token)
                    let codes = status.questionScoreOrgCodes ?? []
                    if !codes.isEmpty {
                        orgCodesText = codes.joined(separator: ",")
                    }
                } catch {
                    // 拉取失败时保留空值，由用户手动填写。
                }
            }
        }
        await loadExamOptions()
    }

    private func loadExamOptions() async {
        do {
            let scores: [ScoreItem] = try await APIClient.shared.get(scoresPath(examName: nil), token: session.token)
            let nextExams = Array(Set(scores.map(\.examName))).sorted { $0.localizedCompare($1) == .orderedDescending }
            exams = nextExams
            if selectedExam.isEmpty || !nextExams.contains(selectedExam) {
                selectedExam = nextExams.first ?? selectedExam
            }
        } catch {
            exams = []
        }
    }

    private func queryQuestionScores() async {
        guard profile?.canQueryQuestionScores == true else { return }
        isLoading = true
        errorMessage = nil
        response = nil
        defer { isLoading = false }

        do {
            let request = SevenDayQuestionScoreRequest(
                examName: selectedExam,
                studentName: studentName,
                examRuCode: examRuCode,
                examGuid: examGuid,
                ruleGuid: ruleGuid,
                classCode: profile?.role == .teacher ? profile?.classCode ?? "" : selectedClassCode,
                orgCodes: profile?.role == .teacher ? [] : splitOrgCodes(orgCodesText),
                km: subjectName,
                startTime: startTime,
                endTime: endTime,
                pageIndex: pageIndex,
                pageSize: pageSize,
                orderBy: ""
            )
            let result: SevenDayQuestionScoreResponse = try await APIClient.shared.post(
                "/settings/seven-day-question-scores",
                body: request,
                token: session.token
            )
            response = result
            if !result.configured || result.message.contains("失败") {
                errorMessage = result.message
            }
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    private func queryPaperImages(studentName: String, studentCode: String) async {
        guard profile?.canQueryQuestionScores == true else { return }
        let trimmedName = studentName.trimmingCharacters(in: .whitespacesAndNewlines)
        let trimmedCode = studentCode.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !selectedExam.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return }
        guard !trimmedName.isEmpty || !trimmedCode.isEmpty else {
            errorMessage = "请先填写姓名，或从学生条目里点查看答题卡"
            return
        }
        isPaperLoading = true
        paperResponse = nil
        errorMessage = nil
        defer { isPaperLoading = false }

        do {
            let request = SevenDayPaperQueryRequest(
                examName: selectedExam,
                studentName: trimmedName,
                studentCode: trimmedCode,
                examRuCode: examRuCode,
                examGuid: examGuid,
                ruleGuid: ruleGuid,
                classCode: profile?.role == .teacher ? profile?.classCode ?? "" : selectedClassCode,
                orgCodes: profile?.role == .teacher ? [] : splitOrgCodes(orgCodesText),
                km: subjectName,
                startTime: startTime,
                endTime: endTime
            )
            let result: SevenDayPaperQueryResponse = try await APIClient.shared.post(
                "/settings/seven-day-paper-images",
                body: request,
                token: session.token
            )
            paperResponse = result
            if (result.imageUrls ?? []).isEmpty {
                errorMessage = result.message
            }
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    private func splitOrgCodes(_ value: String) -> [String] {
        value
            .split { char in
                char == "," || char == "，" || char.isWhitespace || char.isNewline
            }
            .map { String($0).trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
    }

    private func scoresPath(examName: String?) -> String {
        var components = URLComponents()
        components.path = "/grades/scores"
        var query: [URLQueryItem] = []
        if profile?.role == .teacher, let classCode = profile?.classCode {
            query.append(URLQueryItem(name: "classCode", value: classCode))
        } else if profile?.role.canSwitchClass == true, !selectedClassCode.isEmpty {
            query.append(URLQueryItem(name: "classCode", value: selectedClassCode))
        }
        if let examName, !examName.isEmpty {
            query.append(URLQueryItem(name: "examName", value: examName))
        }
        components.queryItems = query.isEmpty ? nil : query
        return components.string ?? "/grades/scores"
    }
}

struct SyncScreen: View {
    @EnvironmentObject private var session: AppSession
    @State private var classes: [ClassOption] = []
    @State private var selectedClassCode = ""
    @State private var recentExamCount = 5
    @State private var status: SevenDayStatusResponse?
    @State private var result: SevenDaySyncResponse?
    @State private var syncTask: SevenDaySyncTask?
    @State private var syncProgress = ""
    @State private var isLoading = false
    @State private var errorMessage: String?

    private var profile: LoginResponse? { session.profile }

    var body: some View {
        Form {
            if profile?.canSyncScores == true {
                Section("七天配置") {
                    LabeledContent("状态", value: status?.configured == true ? "已配置" : "未配置")
                    LabeledContent("账号", value: status?.userCodeMasked ?? "-")
                    LabeledContent("学校", value: status?.schoolCode ?? "-")
                }

                Section("拉取范围") {
                    if profile?.role.canSwitchClass == true {
                        Picker("班级", selection: $selectedClassCode) {
                            Text("全部班级").tag("")
                            ForEach(classes) { item in
                                Text(item.label).tag(item.classCode)
                            }
                        }
                    } else {
                        LabeledContent("班级", value: profile?.className ?? profile?.classCode ?? "本班")
                    }

                    Stepper("最新 \(recentExamCount) 次考试", value: $recentExamCount, in: 1...20)

                    Button {
                        Task { await syncScores() }
                    } label: {
                        HStack {
                            if isLoading {
                                ProgressView()
                            }
                            Text(isLoading ? "拉取中..." : "拉取成绩")
                        }
                    }
                    .disabled(isLoading || status?.configured == false)
                }

                if !syncProgress.isEmpty {
                    Section("同步进度") { Text(syncProgress).font(.footnote) }
                }
                if let result {
                    Section("同步结果") {
                        Text(result.message)
                        LabeledContent("考试", value: "\(result.syncedExamCount ?? 0) 场")
                        LabeledContent("成绩", value: "\(result.upsertedScoreCount ?? 0) 条")
                        if !result.examNames.isEmpty {
                            Text(result.examNames.joined(separator: "、"))
                                .font(.footnote)
                                .foregroundStyle(.secondary)
                        }
                    }
                }

                if let errorMessage {
                    Section {
                        Text(errorMessage)
                            .foregroundStyle(.red)
                    }
                }
            } else {
                Section {
                    Text("当前角色没有拉取成绩权限。")
                        .foregroundStyle(.secondary)
                }
            }
        }
        .task {
            await bootstrap()
        }
        .task(id: syncTask?.id) {
            if let id = syncTask?.id, syncTask?.status == "RUNNING" { await observeSyncTask(id) }
        }
    }

    private func bootstrap() async {
        guard profile?.canSyncScores == true else { return }
        do {
            async let statusResponse: SevenDayStatusResponse = APIClient.shared.get("/settings/seven-day-status", token: session.token)
            if profile?.role.canSwitchClass == true {
                classes = try await APIClient.shared.get("/users/classes", token: session.token)
            }
            status = try await statusResponse
            let current: SevenDaySyncTask? = try await APIClient.shared.get("/settings/seven-day-sync-tasks/current", token: session.token)
            if let current { applySyncTask(current) }
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    private func syncScores() async {
        guard profile?.canSyncScores == true, !isLoading else { return }
        isLoading = true
        errorMessage = nil
        result = nil
        syncProgress = "正在创建同步任务..."
        defer { if syncTask?.status != "RUNNING" { isLoading = false } }
        do {
            let classCode = profile?.role == .teacher ? profile?.classCode ?? "" : selectedClassCode
            let body = SevenDaySyncRequest(classCode: classCode, recentExamCount: recentExamCount)
            let task: SevenDaySyncTask = try await APIClient.shared.post("/settings/seven-day-sync-tasks", body: body, token: session.token)
            applySyncTask(task)
        } catch {
            let recovered: SevenDaySyncTask? = try? await APIClient.shared.get("/settings/seven-day-sync-tasks/current", token: session.token)
            if let recovered, recovered.status == "RUNNING" { applySyncTask(recovered); return }
            errorMessage = error.localizedDescription
            syncProgress = "任务提交未确认，请刷新查看最新同步状态"
        }
    }

    private func applySyncTask(_ task: SevenDaySyncTask) {
        syncTask = task
        isLoading = task.status == "RUNNING"
        syncProgress = "\(task.message ?? "正在同步")（日志 #\(task.id)）"
        if task.status != "RUNNING" {
            result = task.result
            errorMessage = task.status == "FAILED" ? task.message : nil
        }
    }

    private func observeSyncTask(_ id: Int) async {
        while !Task.isCancelled {
            do { try await Task.sleep(for: .seconds(2)) } catch { return }
            do {
                let task: SevenDaySyncTask = try await APIClient.shared.get("/settings/seven-day-sync-tasks/\(id)", token: session.token)
                guard !Task.isCancelled else { return }
                applySyncTask(task)
                if task.status != "RUNNING" { return }
            } catch {
                if Task.isCancelled { return }
                syncProgress = "进度连接暂时中断，正在重连；任务仍在后台运行（日志 #\(id)）"
            }
        }
    }
}

struct AiAnalysisScreen: View {
    @EnvironmentObject private var session: AppSession
    @State private var classes: [ClassOption] = []
    @State private var exams: [String] = []
    @State private var students: [AiStudentOption] = []
    @State private var subjects = ["语文", "数学", "英语", "物理", "化学", "生物", "历史", "政治", "地理"]
    @State private var scope = "CLASS"
    @State private var selectedClassCode = ""
    @State private var selectedExam = ""
    @State private var selectedStudentCode = ""
    @State private var studentName = ""
    @State private var questionSubject = "语文"
    @State private var includeQuestionScores = true
    @State private var teacherFocus = ""
    @State private var answerSheetNotes = ""
    @State private var result: AiAnalysisResponse?
    @State private var isLoading = false
    @State private var isAnalyzing = false
    @State private var errorMessage: String?

    private var profile: LoginResponse? { session.profile }

    var body: some View {
        List {
            if profile?.canAnalyze != true {
                Section {
                    Text("当前账号没有 AI 分析权限。")
                        .foregroundStyle(.secondary)
                }
            } else {
                Section("分析对象") {
                    Picker("范围", selection: $scope) {
                        Text("班级").tag("CLASS")
                        Text("学生").tag("STUDENT")
                    }
                    .pickerStyle(.segmented)
                    if profile?.role.canSwitchClass == true {
                        Picker("班级", selection: $selectedClassCode) {
                            ForEach(classes) { item in
                                Text(item.label).tag(item.classCode)
                            }
                        }
                        .onChange(of: selectedClassCode) { _, _ in
                            Task { await loadOptions() }
                        }
                    } else {
                        LabeledContent("班级", value: profile?.className ?? profile?.classCode ?? "本班")
                    }
                    Picker("考试", selection: $selectedExam) {
                        ForEach(exams, id: \.self) { exam in
                            Text(exam).tag(exam)
                        }
                    }
                    if scope == "STUDENT" {
                        Picker("学生", selection: $selectedStudentCode) {
                            Text("手动输入").tag("")
                            ForEach(students) { student in
                                Text(student.label).tag(student.studentCode)
                            }
                        }
                        .onChange(of: selectedStudentCode) { _, code in
                            studentName = students.first(where: { $0.studentCode == code })?.studentName ?? studentName
                        }
                        TextField("姓名", text: $studentName)
                    }
                    Picker("小题科目", selection: $questionSubject) {
                        ForEach(subjects, id: \.self) { subject in
                            Text(subject).tag(subject)
                        }
                    }
                    Toggle("纳入七天小题分", isOn: $includeQuestionScores)
                }

                Section("补充材料") {
                    TextField("老师关注点", text: $teacherFocus, axis: .vertical)
                        .lineLimit(2...4)
                    if scope == "STUDENT" {
                        TextField("答题卡备注", text: $answerSheetNotes, axis: .vertical)
                            .lineLimit(3...6)
                    }
                }

                Section {
                    Button {
                        Task { await analyze() }
                    } label: {
                        HStack {
                            if isAnalyzing {
                                ProgressView()
                            }
                            Text(isAnalyzing ? "AI 分析中..." : "生成 AI 分析")
                        }
                    }
                    .disabled(isAnalyzing || selectedClassCode.isEmpty || selectedExam.isEmpty || (scope == "STUDENT" && selectedStudentCode.isEmpty && studentName.isEmpty))
                }

                if let errorMessage {
                    Section {
                        Text(errorMessage)
                            .foregroundStyle(.red)
                    }
                }

                if let result {
                    Section("分析结果") {
                        Text(result.message)
                        LabeledContent("模型", value: result.modelName ?? "-")
                        LabeledContent("班级均分", value: format(result.evidence.classTotalAverage))
                        LabeledContent("学校均分", value: format(result.evidence.schoolTotalAverage))
                        LabeledContent("样本", value: "\(result.evidence.studentCount ?? 0) 人")
                    }

                    Section("AI 建议") {
                        Text(result.markdown)
                            .font(.body)
                            .textSelection(.enabled)
                    }

                    if let subjectEvaluations = result.evidence.subjectEvaluations, !subjectEvaluations.isEmpty {
                        Section("学科评价") {
                            ForEach(subjectEvaluations) { item in
                                AiSubjectEvaluationCard(item: item)
                            }
                        }
                    } else if let subjectStats = result.evidence.subjectStats, !subjectStats.isEmpty {
                        Section("学科证据") {
                            ForEach(subjectStats) { item in
                                VStack(alignment: .leading, spacing: 4) {
                                    Text(item.label)
                                        .font(.headline)
                                    Text("班均 \(format(item.average)) / 校均 \(format(item.schoolAverage)) / 最高 \(format(item.max)) / 最低 \(format(item.min))")
                                        .font(.footnote)
                                        .foregroundStyle(.secondary)
                                }
                            }
                        }
                    }

                    if let student = result.evidence.selectedStudent {
                        Section("学生画像") {
                            VStack(alignment: .leading, spacing: 8) {
                                Text(student.studentName)
                                    .font(.headline)
                                Text("\(student.className) / \(student.studentCode)")
                                    .font(.subheadline)
                                    .foregroundStyle(.secondary)
                                Text("总分 \(format(student.total)) / 班排 \(student.classRank.map(String.init) ?? "-") / 校排 \(student.schoolRank.map(String.init) ?? "-")")
                                    .font(.footnote)
                            }

                            if let weakSubjects = result.evidence.selectedStudentWeakSubjects, !weakSubjects.isEmpty {
                                VStack(alignment: .leading, spacing: 6) {
                                    Text("薄弱科目")
                                        .font(.subheadline.weight(.semibold))
                                    ForEach(weakSubjects, id: \.self) { subject in
                                        Text(subject)
                                            .font(.footnote)
                                            .foregroundStyle(.secondary)
                                    }
                                }
                            }
                        }
                    } else if let classWeakSubjects = result.evidence.classWeakSubjects, !classWeakSubjects.isEmpty {
                        Section("班级薄弱科目") {
                            Text(classWeakSubjects.joined(separator: "、"))
                                .foregroundStyle(.secondary)
                        }
                    }

                    if let rateAnalysis = result.evidence.questionScores?.rateAnalysis,
                       let weakRates = rateAnalysis.weakQuestions,
                       !weakRates.isEmpty {
                        Section("得分率薄弱小题") {
                            Text(rateAnalysis.message ?? "已拉取七天小题得分率。")
                                .foregroundStyle(.secondary)
                            ForEach(weakRates) { item in
                                SmallQuestionRateCard(item: item, classMatched: rateAnalysis.classMatched == true)
                            }
                        }
                    } else if let weakQuestions = result.evidence.questionScores?.weakQuestions, !weakQuestions.isEmpty {
                        Section("薄弱小题") {
                            ForEach(weakQuestions) { item in
                                Text("第 \(item.no) 题：\(format(item.averageScore))/\(format(item.fullScore))，得分率 \(item.averageRate.map { "\(Int($0 * 100))%" } ?? "-")")
                            }
                        }
                    }

                    if let answerSheets = result.evidence.answerSheets, !answerSheets.isEmpty {
                        Section("答题卡") {
                            ForEach(answerSheets) { sheet in
                                VStack(alignment: .leading, spacing: 6) {
                                    Text(sheet.subject)
                                        .font(.headline)
                                    if let note = sheet.note, !note.isEmpty {
                                        Text(note)
                                            .foregroundStyle(.secondary)
                                    }
                                    if let summary = sheet.aiVisionSummary, !summary.isEmpty {
                                        Text(summary)
                                            .font(.footnote)
                                            .foregroundStyle(.primary)
                                    } else if let status = sheet.aiVisionStatus, !status.isEmpty {
                                        Text(status)
                                            .font(.footnote)
                                            .foregroundStyle(.secondary)
                                    }
                                    ForEach(sheet.imageUrls, id: \.self) { url in
                                        if let link = URL(string: url) {
                                            Link("查看答题卡", destination: link)
                                        }
                                    }
                                    if sheet.imageUrls.isEmpty {
                                        Text("七天未返回该科答题卡图片。")
                                            .font(.footnote)
                                            .foregroundStyle(.secondary)
                                    }
                                }
                            }
                        }
                    }

                    if let warnings = result.evidence.dataWarnings, !warnings.isEmpty {
                        Section("数据提醒") {
                            ForEach(warnings, id: \.self) { warning in
                                Text(warning)
                                    .foregroundStyle(.secondary)
                            }
                        }
                    }
                } else if isLoading {
                    Section {
                        HStack {
                            ProgressView()
                            Text("AI 分析选项加载中...")
                                .foregroundStyle(.secondary)
                        }
                    }
                }
            }
        }
        .scrollContentBackground(.hidden)
        .background(AppBackground())
        .task {
            await loadOptions()
        }
    }

    private func loadOptions() async {
        guard profile?.canAnalyze == true else { return }
        if profile?.role == .teacher {
            selectedClassCode = profile?.classCode ?? ""
        }
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }
        do {
            let path = selectedClassCode.isEmpty
                ? "/ai-analysis/options"
                : "/ai-analysis/options?classCode=\(selectedClassCode.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? selectedClassCode)"
            let options: AiAnalysisOptions = try await APIClient.shared.get(path, token: session.token)
            classes = options.classes
            students = options.students
            exams = options.examNames
            subjects = options.subjects.isEmpty ? subjects : options.subjects
            if selectedClassCode.isEmpty, let firstClass = options.classes.first {
                selectedClassCode = firstClass.classCode
            }
            if selectedExam.isEmpty || !options.examNames.contains(selectedExam) {
                selectedExam = options.examNames.first ?? selectedExam
            }
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    private func analyze() async {
        isAnalyzing = true
        errorMessage = nil
        result = nil
        defer { isAnalyzing = false }
        do {
            let request = AiAnalysisRequest(
                scope: scope,
                examName: selectedExam,
                classCode: selectedClassCode,
                studentCode: selectedStudentCode,
                studentName: studentName,
                questionSubject: questionSubject,
                includeQuestionScores: includeQuestionScores,
                answerSheetNotes: answerSheetNotes.isEmpty ? [:] : [questionSubject: answerSheetNotes],
                teacherFocus: teacherFocus
            )
            result = try await APIClient.shared.post("/ai-analysis", body: request, token: session.token)
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}

struct AccountScreen: View {
    @EnvironmentObject private var session: AppSession

    var body: some View {
        List {
            Section {
                HStack(spacing: 14) {
                    Image(systemName: "person.crop.circle.fill")
                        .font(.system(size: 48))
                        .foregroundStyle(.blue)
                    VStack(alignment: .leading, spacing: 4) {
                        Text(session.profile?.displayName ?? "-")
                            .font(.headline)
                        Text(session.profile?.username ?? "-")
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                    }
                }
                .padding(.vertical, 8)
            }

            Section("权限") {
                LabeledContent("角色", value: session.profile?.role.title ?? "-")
                LabeledContent("班级", value: session.profile?.className ?? session.profile?.classCode ?? "全年级")
                if let studentCode = session.profile?.studentCode {
                    LabeledContent("学生学号", value: studentCode)
                }
                if session.profile?.role == .admin {
                    NavigationLink("用户功能权限") { UserPermissionsScreen() }
                }
            }

            Section {
                Link("查看源码 · AGPL-3.0", destination: sourceURL)
            }

            Section {
                Button(role: .destructive) {
                    session.logout()
                } label: {
                    Label("退出登录", systemImage: "rectangle.portrait.and.arrow.right")
                }
            }
        }
        .scrollContentBackground(.hidden)
        .background(AppBackground())
    }
}

struct UserPermissionsScreen: View {
    @EnvironmentObject private var session: AppSession
    @State private var users: [ManagedUser] = []
    @State private var keyword = ""
    @State private var editingUser: ManagedUser?
    @State private var errorMessage: String?
    @State private var loading = false

    private var visibleUsers: [ManagedUser] {
        users.filter { keyword.isEmpty || "\($0.username) \($0.displayName)".localizedCaseInsensitiveContains(keyword) }
    }

    var body: some View {
        List {
            if loading { ProgressView("正在加载用户") }
            if let errorMessage { Text(errorMessage).foregroundStyle(.red) }
            ForEach(visibleUsers) { user in
                Button { editingUser = user } label: {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("\(user.displayName) · \(user.roleType.title)")
                        Text("\(user.username) · \(user.featurePermissions.count) 项权限").font(.footnote).foregroundStyle(.secondary)
                    }
                }
            }
        }
        .navigationTitle("用户功能权限")
        .searchable(text: $keyword, prompt: "姓名 / 用户名")
        .task { await load() }
        .refreshable { await load() }
        .sheet(item: $editingUser) { user in
            NavigationStack {
                UserPermissionEditor(user: user) { saved in
                    if let index = users.firstIndex(where: { $0.id == saved.id }) { users[index] = saved }
                }
            }
        }
    }

    private func load() async {
        loading = true; errorMessage = nil
        defer { loading = false }
        await session.refreshPermissions()
        guard session.profile?.role == .admin else { users = []; errorMessage = "仅管理员可配置权限"; return }
        do { users = try await APIClient.shared.get("/users", token: session.token) }
        catch { users = []; errorMessage = error.localizedDescription }
    }
}

struct UserPermissionEditor: View {
    @EnvironmentObject private var session: AppSession
    @Environment(\.dismiss) private var dismiss
    let user: ManagedUser
    let onSave: (ManagedUser) -> Void
    @State private var selected: Set<String>
    @State private var saving = false
    @State private var errorMessage: String?

    init(user: ManagedUser, onSave: @escaping (ManagedUser) -> Void) {
        self.user = user
        self.onSave = onSave
        _selected = State(initialValue: Set(user.featurePermissions))
    }

    var body: some View {
        Form {
            Section {
                ForEach(FeatureOption.available(for: user.roleType)) { feature in
                    Toggle(feature.title, isOn: Binding(get: { selected.contains(feature.id) }, set: { enabled in
                        if enabled { selected.insert(feature.id) } else { selected.remove(feature.id) }
                    }))
                    .disabled(user.roleType == .admin || saving)
                }
            } footer: {
                Text(user.roleType == .admin ? "管理员固定拥有全部权限" : "发布与撤回成绩需要单独授权")
            }
            if let errorMessage { Text(errorMessage).foregroundStyle(.red) }
        }
        .navigationTitle(user.displayName)
        .navigationBarTitleDisplayMode(.inline)
        .interactiveDismissDisabled(saving)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() }.disabled(saving) }
            ToolbarItem(placement: .confirmationAction) {
                Button(saving ? "保存中" : "保存") { Task { await save() } }.disabled(saving || user.roleType == .admin)
            }
        }
    }

    private func save() async {
        guard !saving else { return }
        saving = true; errorMessage = nil
        defer { saving = false }
        do {
            let saved: ManagedUser = try await APIClient.shared.put("/users/\(user.id)/permissions", body: UpdatePermissionsRequest(featurePermissions: selected.sorted()), token: session.token)
            onSave(saved)
            dismiss()
        } catch { errorMessage = error.localizedDescription }
    }
}

struct DisciplineScreen: View {
    @EnvironmentObject private var session: AppSession
    @State private var classes: [ClassOption] = []
    @State private var students: [AiStudentOption] = []
    @State private var selectedClassCode = ""
    @State private var selectedStudentCode = ""
    @State private var level: DisciplineLevel = .normal
    @State private var deductScore = "2"
    @State private var content = ""
    @State private var overview: DisciplineOverview?
    @State private var isLoading = false
    @State private var isSaving = false
    @State private var message: String?

    private var profile: LoginResponse? { session.profile }
    private var effectiveClassCode: String {
        profile?.role == .teacher ? profile?.classCode ?? "" : selectedClassCode
    }
    private var selectedStudent: AiStudentOption? {
        students.first { $0.studentCode == selectedStudentCode }
    }

    var body: some View {
        List {
            if profile?.canManageDiscipline == true {
                inputSection
            }
            statusSection
            noticesSection
            rankingsSection
            recordsSection
        }
        .listStyle(.plain)
        .scrollContentBackground(.hidden)
        .background(AppBackground())
        .refreshable { await reloadAll() }
        .task { await bootstrap() }
        .toolbar {
            Button {
                Task { await reloadAll() }
            } label: {
                Image(systemName: "arrow.clockwise")
            }
        }
    }

    private var inputSection: some View {
        Section("新增违纪") {
            if profile?.role.canSwitchClass == true {
                Picker("班级", selection: $selectedClassCode) {
                    Text("全部班级").tag("")
                    ForEach(classes) { item in
                        Text(item.label).tag(item.classCode)
                    }
                }
                .onChange(of: selectedClassCode) { _, _ in
                    selectedStudentCode = ""
                    Task {
                        await loadStudents()
                        await loadOverview()
                    }
                }
            } else {
                LabeledContent("班级", value: profile?.className ?? profile?.classCode ?? "当前班级")
            }
            Picker("违纪人", selection: $selectedStudentCode) {
                Text("请选择学生").tag("")
                ForEach(students) { student in
                    Text(student.label).tag(student.studentCode)
                }
            }
            Picker("级别", selection: $level) {
                ForEach(DisciplineLevel.allCases) { item in
                    Text(item.title).tag(item)
                }
            }
            .onChange(of: level) { _, next in
                deductScore = format(next.defaultScore)
            }
            TextField("扣除分数", text: $deductScore)
                .keyboardType(.decimalPad)
            TextField("具体违纪内容", text: $content, axis: .vertical)
                .lineLimit(3...6)
            Button {
                Task { await submit() }
            } label: {
                HStack {
                    if isSaving { ProgressView() }
                    Text(isSaving ? "保存中..." : "新增违纪记录")
                }
            }
            .disabled(isSaving || selectedStudent == nil || content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
        }
    }

    @ViewBuilder
    private var statusSection: some View {
        if isLoading {
            Section {
                HStack {
                    ProgressView()
                    Text("违纪记录加载中...")
                        .foregroundStyle(.secondary)
                }
            }
        } else if let message {
            Section {
                Text(message)
                    .foregroundStyle(message.contains("失败") ? .red : .secondary)
            }
        }
    }

    private var noticesSection: some View {
        Section("最近通知") {
            let notices = overview?.notifications ?? []
            if notices.isEmpty {
                Text("暂无通知")
                    .foregroundStyle(.secondary)
            } else {
                ForEach(notices.prefix(5)) { notice in
                    VStack(alignment: .leading, spacing: 6) {
                        Text(notice.title)
                            .font(.headline)
                        Text(notice.message)
                            .foregroundStyle(.secondary)
                        Text(shortDate(notice.createdAt))
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }
            }
        }
    }

    private var rankingsSection: some View {
        Section("扣分排名") {
            let rankings = overview?.rankings ?? []
            if rankings.isEmpty {
                Text("当前没有违纪扣分")
                    .foregroundStyle(.secondary)
            } else {
                ForEach(Array(rankings.prefix(20).enumerated()), id: \.element.id) { index, item in
                    HStack {
                        Text("\(index + 1)")
                            .font(.headline)
                            .foregroundStyle(.blue)
                            .frame(width: 28)
                        VStack(alignment: .leading, spacing: 4) {
                            Text(item.studentName)
                                .font(.headline)
                            Text("\(item.className) / \(item.recordCount) 次")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                        Spacer()
                        Text("\(format(item.totalDeductScore)) 分")
                            .font(.headline)
                            .foregroundStyle(.blue)
                    }
                }
            }
        }
    }

    private var recordsSection: some View {
        Section("违纪明细") {
            let records = overview?.records ?? []
            if records.isEmpty {
                Text("暂无违纪记录")
                    .foregroundStyle(.secondary)
            } else {
                ForEach(records) { record in
                    VStack(alignment: .leading, spacing: 8) {
                        HStack {
                            Text(record.studentName)
                                .font(.headline)
                            Spacer()
                            Text("-\(format(record.deductScore))")
                                .font(.headline)
                                .foregroundStyle(.blue)
                        }
                        Text("\(record.className) / \(record.levelText)")
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                        Text(record.content)
                        Text("\(record.recordedByName) / \(shortDate(record.occurredAt))")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                    .padding(.vertical, 4)
                }
            }
        }
    }

    private func bootstrap() async {
        if profile?.role.canSwitchClass == true {
            await loadClasses()
        }
        if profile?.role == .teacher {
            selectedClassCode = profile?.classCode ?? ""
        }
        await loadStudents()
        await loadOverview()
    }

    private func reloadAll() async {
        await loadStudents()
        await loadOverview()
    }

    private func loadClasses() async {
        do {
            classes = try await APIClient.shared.get("/users/classes", token: session.token)
        } catch {
            classes = []
        }
    }

    private func loadStudents() async {
        guard profile?.canManageDiscipline == true else { return }
        var components = URLComponents()
        components.path = "/users/students"
        if !effectiveClassCode.isEmpty {
            components.queryItems = [URLQueryItem(name: "classCode", value: effectiveClassCode)]
        }
        do {
            students = try await APIClient.shared.get(components.string ?? "/users/students", token: session.token)
        } catch {
            students = []
        }
    }

    private func loadOverview() async {
        isLoading = true
        defer { isLoading = false }
        var components = URLComponents()
        components.path = "/discipline/overview"
        if !effectiveClassCode.isEmpty {
            components.queryItems = [URLQueryItem(name: "classCode", value: effectiveClassCode)]
        }
        do {
            overview = try await APIClient.shared.get(components.string ?? "/discipline/overview", token: session.token)
        } catch {
            message = error.localizedDescription
        }
    }

    private func submit() async {
        guard let selectedStudent else { return }
        isSaving = true
        defer { isSaving = false }
        do {
            let request = CreateDisciplineRecordRequest(
                studentId: selectedStudent.id ?? 0,
                level: level,
                content: content.trimmingCharacters(in: .whitespacesAndNewlines),
                deductScore: Double(deductScore) ?? 0
            )
            let _: DisciplineRecord = try await APIClient.shared.post("/discipline/records", body: request, token: session.token)
            content = ""
            message = "违纪记录已新增，移动端通知会自动显示。"
            await loadOverview()
        } catch {
            message = error.localizedDescription
        }
    }
}

struct AiSubjectEvaluationCard: View {
    let item: AiSubjectEvaluation

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .firstTextBaseline) {
                Text(item.label)
                    .font(.headline)
                Spacer()
                Text(item.level)
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(toneColor)
                    .padding(.horizontal, 9)
                    .padding(.vertical, 5)
                    .background(.thinMaterial, in: Capsule())
            }

            HStack(alignment: .firstTextBaseline) {
                Text(item.metricLabel)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                Spacer()
                Text(item.metricValue)
                    .font(.title3.bold())
                    .foregroundStyle(toneColor)
            }

            Text(item.compareText)
                .font(.footnote)
                .foregroundStyle(.secondary)
            if !item.rankText.isEmpty {
                Text(item.rankText)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
            Text(item.evaluation)
                .font(.subheadline.weight(.semibold))
            Text(item.action)
                .font(.footnote)
                .foregroundStyle(.secondary)
        }
        .padding(.vertical, 4)
    }

    private var toneColor: Color {
        if item.focus || item.tone == "danger" {
            return .red
        }
        if item.tone == "warning" {
            return .orange
        }
        if item.tone == "good" {
            return .green
        }
        return .blue
    }
}

struct ScoreCard: View {
    let score: ScoreItem

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .top) {
                VStack(alignment: .leading, spacing: 3) {
                    Text(score.studentName)
                        .font(.headline)
                    Text("\(score.className) / \(score.studentCode)")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }
                Spacer()
                VStack(alignment: .trailing, spacing: 3) {
                    Text(format(score.total))
                        .font(.title2.bold())
                    Text("总分")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }

            HStack {
                RankBadge(title: "班排", value: score.classRank)
                RankBadge(title: "级排", value: score.gradeRank)
                Spacer()
                Text(score.examName)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }

            LazyVGrid(columns: [GridItem(.adaptive(minimum: 72), spacing: 8)], spacing: 8) {
                SubjectPill(name: "语文", value: score.chinese)
                SubjectPill(name: "数学", value: score.math)
                SubjectPill(name: "英语", value: score.english)
                SubjectPill(name: "物理", value: score.physics)
                SubjectPill(name: "化学", value: score.chemistry)
                SubjectPill(name: "生物", value: score.biology)
                SubjectPill(name: "历史", value: score.history)
                SubjectPill(name: "政治", value: score.politics)
                SubjectPill(name: "地理", value: score.geography)
            }
        }
        .padding(16)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
    }
}

struct GroupCard: View {
    let group: GroupPerformance

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("#\(group.rank ?? 0) \(group.groupName)")
                    .font(.headline)
                Spacer()
                Text(format(group.averageTotal))
                    .font(.title2.bold())
            }
            Text("成员：\((group.memberNames ?? []).joined(separator: "、"))")
                .font(.subheadline)
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
            Text("强势：\((group.strengthSubjects ?? ["待分析"]).joined(separator: "、"))")
                .font(.footnote)
            Text("弱势：\((group.weakSubjects ?? ["待分析"]).joined(separator: "、"))")
                .font(.footnote)
            if let summary = group.analysisSummary, !summary.isEmpty {
                Text(summary)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .padding(16)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
    }
}

struct QuestionScoreDetail: Identifiable, Hashable {
    let id: Int
    let no: Int
    let type: String
    let score: String
    let fullScore: String
    let answer: String

    var numericScore: Double? {
        Double(score.filter { "0123456789.-".contains($0) })
    }
}

struct QuestionScoreDisplayRow: Identifiable, Hashable {
    let id: String
    let studentName: String
    let studentCode: String
    let className: String
    let fullScore: String
    let objectiveScore: String
    let subjectiveScore: String
    let questions: [QuestionScoreDetail]

    init(row: [String: JSONValue], index: Int) {
        let studentName = QuestionScoreDisplayRow.pick(row, keys: ["StudentName", "studentName", "Name", "name"])
        let studentCode = QuestionScoreDisplayRow.pick(row, keys: ["StudentCode", "studentCode", "Code", "code"])
        let className = QuestionScoreDisplayRow.pick(row, keys: ["ClassName", "className", "OrgName", "orgName"])
        self.studentName = studentName.isEmpty ? "第 \(index + 1) 位学生" : studentName
        self.studentCode = studentCode
        self.className = className
        self.fullScore = QuestionScoreDisplayRow.pick(row, keys: ["FullScore", "fullScore", "TotalScore", "totalScore"])
        self.objectiveScore = QuestionScoreDisplayRow.pick(row, keys: ["ObjectiveScore", "objectiveScore"])
        self.subjectiveScore = QuestionScoreDisplayRow.pick(row, keys: ["SubjectiveScore", "subjectiveScore"])
        self.questions = QuestionScoreDisplayRow.parseQuestionDetails(row["ThInfos"] ?? row["thInfos"] ?? row["QuestionInfos"] ?? row["questionInfos"])
        self.id = "\(index)-\(studentCode.isEmpty ? self.studentName : studentCode)"
    }

    var subtitle: String {
        [className, studentCode.isEmpty || studentCode == "-" ? "" : "本场考号 \(studentCode)"].filter { !$0.isEmpty }.joined(separator: " / ")
    }

    var sortKey: String {
        "\(studentName)\(studentCode)"
    }

    func score(at index: Int) -> Double? {
        guard questions.indices.contains(index) else { return nil }
        return questions[index].numericScore
    }

    private static func pick(_ row: [String: JSONValue], keys: [String]) -> String {
        for key in keys {
            guard let value = row[key] else { continue }
            let text = value.displayText
            if text != "-" {
                return text
            }
        }
        return ""
    }

    private static func parseQuestionDetails(_ value: JSONValue?) -> [QuestionScoreDetail] {
        guard let value else { return [] }
        let rawText = value.displayText
        guard !rawText.isEmpty, rawText != "-" else { return [] }
        return rawText
            .components(separatedBy: " / ")
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
            .enumerated()
            .map { index, item in
                guard let data = item.data(using: .utf8),
                      let object = try? JSONDecoder().decode([String: JSONValue].self, from: data)
                else {
                    return QuestionScoreDetail(id: index, no: index + 1, type: "第 \(index + 1) 题", score: item, fullScore: "-", answer: "-")
                }
                return QuestionScoreDetail(
                    id: index,
                    no: index + 1,
                    type: pick(object, keys: ["QuestionType", "questionType"]).isEmpty ? "第 \(index + 1) 题" : pick(object, keys: ["QuestionType", "questionType"]),
                    score: pick(object, keys: ["ScoreText", "Score", "score"]).isEmpty ? "-" : pick(object, keys: ["ScoreText", "Score", "score"]),
                    fullScore: pick(object, keys: ["FullScore", "fullScore"]).isEmpty ? "-" : pick(object, keys: ["FullScore", "fullScore"]),
                    answer: pick(object, keys: ["Answer", "answer"]).isEmpty ? "-" : pick(object, keys: ["Answer", "answer"])
                )
            }
    }
}

struct QuestionScoreCard: View {
    let row: QuestionScoreDisplayRow
    let onOpenPaper: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .top) {
                VStack(alignment: .leading, spacing: 4) {
                    Text(row.studentName)
                        .font(.headline)
                    Text(row.subtitle.isEmpty ? "学生信息未返回" : row.subtitle)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }
                Spacer()
                Text(row.fullScore.isEmpty ? "-" : row.fullScore)
                    .font(.title2.bold())
                    .foregroundStyle(.blue)
            }
            HStack {
                Text("客观分 \(row.objectiveScore.isEmpty ? "-" : row.objectiveScore)")
                Text("主观分 \(row.subjectiveScore.isEmpty ? "-" : row.subjectiveScore)")
            }
            .font(.caption.weight(.semibold))
            .foregroundStyle(.secondary)

            Button("查看答题卡", action: onOpenPaper)
                .buttonStyle(.bordered)

            if row.questions.isEmpty {
                Text("七天接口没有返回可拆分的小题详情。")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            } else {
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 92), spacing: 8)], spacing: 8) {
                    ForEach(row.questions) { question in
                        VStack(alignment: .leading, spacing: 4) {
                            Text("\(question.no)")
                                .font(.headline)
                            Text("\(question.score)/\(question.fullScore)")
                                .font(.footnote.weight(.bold))
                                .foregroundStyle(.blue)
                            Text(question.answer == "-" ? question.type : "\(question.type) / 答案 \(question.answer)")
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                                .lineLimit(2)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(10)
                        .background(.background.opacity(0.70), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }
                }
            }
        }
        .padding(16)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
    }
}

struct SmallQuestionRateCard: View {
    let item: SmallQuestionRateItem
    let classMatched: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .firstTextBaseline) {
                Text("第 \(item.th ?? item.no.map(String.init) ?? "-") 题")
                    .font(.headline)
                Spacer()
                Text(item.level ?? "得分率")
                    .font(.caption.weight(.semibold))
                    .padding(.horizontal, 10)
                    .padding(.vertical, 5)
                    .background(tint.opacity(0.14), in: Capsule())
                    .foregroundStyle(tint)
            }
            Text("\(formatPercent(item.targetRate))")
                .font(.title3.bold())
                .foregroundStyle(.blue)
            Text("均分 \(format(item.targetAvg)) / \(format(item.fullScore)) / 全校 \(formatPercent(item.schoolRate))")
                .font(.footnote)
                .foregroundStyle(.secondary)
            if classMatched {
                Text("较全校 \(signedPercent(item.rateGap))")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(tint)
            }
            if let analysis = item.analysis, !analysis.isEmpty {
                Text(analysis)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
        }
        .padding(14)
        .background(tint.opacity(0.08), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
    }

    private var tint: Color {
        switch item.tone {
        case "danger":
            return .red
        case "warning":
            return .orange
        case "good":
            return .green
        default:
            return .blue
        }
    }

    private func format(_ value: Double?) -> String {
        guard let value else { return "-" }
        return value.formatted(.number.precision(.fractionLength(0...2)))
    }

    private func formatPercent(_ value: Double?) -> String {
        guard let value else { return "-" }
        return "\(format(value))%"
    }

    private func signedPercent(_ value: Double?) -> String {
        guard let value else { return "-" }
        let prefix = value > 0 ? "+" : ""
        return "\(prefix)\(format(value))%"
    }
}

struct StatTile: View {
    let title: String
    let value: String
    let symbol: String

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Image(systemName: symbol)
                .font(.title2)
                .foregroundStyle(.blue)
            Text(value)
                .font(.title2.bold())
            Text(title)
                .font(.subheadline)
                .foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
    }
}

struct FeatureRow: View {
    let title: String
    let detail: String
    let symbol: String

    var body: some View {
        HStack(spacing: 14) {
            Image(systemName: symbol)
                .font(.title3)
                .foregroundStyle(.blue)
                .frame(width: 34, height: 34)
                .background(.blue.opacity(0.10), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            VStack(alignment: .leading, spacing: 3) {
                Text(title)
                    .font(.headline)
                Text(detail)
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
    }
}

struct RankBadge: View {
    let title: String
    let value: Int?

    var body: some View {
        Text("\(title) \(value.map(String.init) ?? "-")")
            .font(.caption.weight(.semibold))
            .padding(.horizontal, 10)
            .padding(.vertical, 6)
            .background(.blue.opacity(0.10), in: Capsule())
            .foregroundStyle(.blue)
    }
}

struct SubjectPill: View {
    let name: String
    let value: Double?

    var body: some View {
        HStack(spacing: 4) {
            Text(name)
                .foregroundStyle(.secondary)
            Text(format(value))
                .fontWeight(.semibold)
        }
        .font(.caption)
        .frame(maxWidth: .infinity)
        .padding(.vertical, 7)
        .background(.background.opacity(0.70), in: Capsule())
    }
}

struct AppBackground: View {
    var body: some View {
        LinearGradient(
            colors: [
                Color(uiColor: .systemGroupedBackground),
                Color.blue.opacity(0.08),
                Color(uiColor: .secondarySystemGroupedBackground)
            ],
            startPoint: .topLeading,
            endPoint: .bottomTrailing
        )
        .ignoresSafeArea()
    }
}

private func format(_ value: Double?) -> String {
    guard let value else { return "-" }
    if value.rounded() == value {
        return String(Int(value))
    }
    return String(format: "%.1f", value)
}

private func shortDate(_ value: String?) -> String {
    guard let value, !value.isEmpty else { return "-" }
    return String(value.replacingOccurrences(of: "T", with: " ").prefix(16))
}

private extension JSONValue {
    var displayText: String {
        switch self {
        case .string(let value):
            return value.isEmpty ? "-" : value
        case .number(let value):
            if value.rounded() == value {
                return String(Int(value))
            }
            return String(format: "%.2f", value)
        case .bool(let value):
            return value ? "是" : "否"
        case .object(let value):
            return value.isEmpty ? "-" : "{...}"
        case .array(let value):
            return value.isEmpty ? "-" : value.map(\.displayText).joined(separator: " / ")
        case .null:
            return "-"
        }
    }
}
