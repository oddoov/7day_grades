# SPDX-License-Identifier: AGPL-3.0-only
import os
import requests
import json
import pandas as pd
from time import sleep
import datetime
import random
import string

BASE_URL = "https://fx.7net.cc"
LOGIN_URL = f"{BASE_URL}/fx/User/Login"
ENTRY_SCHOOL_URL = f"{BASE_URL}/fx/User/EntryTenant"
EXAM_LIST_URL = f"{BASE_URL}/fx/ExamInfo/List"
RULE_LIST_URL = f"{BASE_URL}/fx/ExamInfo/ExamInfoRuleList"
SCORE_LIST_URL = f"{BASE_URL}/fx/ComprehensiveScore/ComprehensiveScoreListV2"

USER_CODE = os.getenv("SEVEN_DAY_USER_CODE", "").strip()
PASSWORD = os.getenv("SEVEN_DAY_PASSWORD", "")

SCHOOL_CODE = os.getenv("SEVEN_DAY_SCHOOL_CODE", "").strip()

SUBJECTS = ["语文", "数学", "英语", "物理", "化学", "生物"]
RECENT_EXAMS_COUNT = 5

# 年级标识。升级只改这一处：高一 G1，高二 G2，高三 G3。
# 接口的班级标识也跟着年级走，高一是 G1xx，高二是 G2xx。
GRADE = os.getenv("SEVEN_DAY_GRADE", "G2").strip().upper() or "G2"
GRADE_LABELS = {"G1": "高一", "G2": "高二", "G3": "高三"}
GRADE_LABEL = GRADE_LABELS.get(GRADE, GRADE)


def build_class_code_map(grade):
    """展示班级名 -> 接口内部班级标识。

    标准班组 2501~2519 对应 {grade}01~{grade}19，
    扩展班组 MJ2501~MJ2505 对应 {grade}21~{grade}25。
    """
    mapping = {}
    for index in range(1, 20):
        mapping[f"25{index:02d}"] = f"{grade}{index:02d}"
    for index in range(1, 6):
        mapping[f"MJ25{index:02d}"] = f"{grade}{20 + index}"
    mapping["2051"] = f"{grade}01"
    return mapping


CLASS_CODE_MAP = build_class_code_map(GRADE)


def current_school_year_range():
    """七天网络按学年过滤考试，8 月起算新学年。"""
    today = datetime.date.today()
    start_year = today.year if today.month >= 8 else today.year - 1
    return f"{start_year}-08-01", f"{start_year + 1}-07-31"


def generate_guid():
    return "".join(random.choices(string.ascii_lowercase + string.digits, k=13))

def login():
    headers = {
        "Content-Type": "application/json;charset=UTF-8",
        "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36 Edg/128.0.0.0",
        "Origin": BASE_URL,
        "Referer": BASE_URL + "/",
    }

    payload = {"userCode": USER_CODE, "password": PASSWORD}
    session = requests.Session()
    response = session.post(LOGIN_URL, json=payload, headers=headers, timeout=15)

    if response.status_code == 200 and "success" in response.text.lower():
        print("登录成功")
        token = response.json().get("data", {}).get("token", "")

        return session, token
    else:
        print("登录失败:", response.status_code)
        return None, None

def enter_school(session, token):
    headers = {
        "Content-Type": "application/json;charset=UTF-8",
        "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36 Edg/128.0.0.0",
        "Origin": BASE_URL,
        "Referer": BASE_URL + "/#/exams/list",
    }

    payload = {"code": SCHOOL_CODE, "globalRole": "2", "token": token}
    response = session.post(ENTRY_SCHOOL_URL, json=payload, headers=headers, timeout=15)

    print("进入学校状态码:", response.status_code)
    if response.status_code == 200:
        print("成功进入学校")
    else:
        print("进入学校失败:", response.status_code)

def get_exam_list(session, token):
    headers = {
        "Content-Type": "application/json;charset=UTF-8",
        "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36 Edg/128.0.0.0",
        "Origin": BASE_URL,
        "Referer": BASE_URL + "/#/exams/list",
        "Authorization": f"Bearer {token}",
    }

    start_time, end_time = current_school_year_range()

    payload = {
        "DataSource": "-1",
        "endTime": end_time,
        "examName": "",
        "examType": "周测",
        "grade": GRADE,
        "pageIndex": 1,
        "pageSize": 50,
        "publicType": "",
        "startTime": start_time,
        "timedata": "",
        "token": token,
        "year": ""
    }

    response = session.post(EXAM_LIST_URL, json=payload, headers=headers, timeout=15)

    if response.status_code == 200:
        data = response.json()
        exams = data.get("data", {}).get("list", [])
        print(f"找到 {len(exams)} 条考试（年级 {GRADE} / 学年 {start_time} ~ {end_time}）")
        if not exams:
            print("提示: 没查到考试，先确认 GRADE 是否为当前年级，以及学年区间是否覆盖考试日期。")
        return exams
    else:
        print("列表失败:", response.status_code)
        return []

def get_rule_guid(session, token, exam):
    headers = {
        "Content-Type": "application/json;charset=UTF-8",
        "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36 Edg/128.0.0.0",
        "Origin": BASE_URL,
        "Referer": BASE_URL + "/#/exams/list",
    }

    payload = {"examGuid": exam['Guid']}
    response = session.post(RULE_LIST_URL, json=payload, headers=headers, timeout=15)

    print(f"获取模板列表 ({exam['Name']}): {response.status_code}")

    if response.status_code == 200:
        data = response.json()
        rules = data.get("data", {}).get("list", [])
        for rule in rules:
            rule_name = rule.get("Name", "")
            if "原始分" in rule_name or "原始分报告" in rule_name:
                print("找到原始分模板")
                return rule.get("RuleGuid")
        if rules:
            print("未找到原始分，使用第一个模板")
            return rules[0].get("RuleGuid")
    print(f"获取模板失败 ({exam['Name']})")
    return None

def normalize_class_codes(class_codes):
    normalized = []
    for class_code in class_codes:
        code = class_code.strip()
        if not code:
            continue
        normalized.append(CLASS_CODE_MAP.get(code, code))
    return list(dict.fromkeys(normalized))


def get_subject_scores(session, token, exam, subject, rule_guid, class_codes):
    headers = {
        "Content-Type": "application/json;charset=UTF-8",
        "User-Agent": "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/147.0.0.0 Safari/537.36",
        "Origin": BASE_URL,
        "Referer": BASE_URL + "/",
        "guid": generate_guid(),
        "Accept": "application/json, text/plain, */*",
    }

    all_scores = []
    page_index = 1
    page_size = 100

    while True:
        payload = {
            "Km": subject,
            "Schooles": [],
            "Classes": class_codes,
            "ClassType": 2,
            "StudentNameOrCode": "",
            "ExamGuid": exam['Guid'],
            "OrderBy": "",
            "PageIndex": page_index,
            "PageSize": page_size,
            "RuleGuid": rule_guid,
            "SelectCombination": -1,
            "token": token
        }

        response = session.post(SCORE_LIST_URL, json=payload, headers=headers, timeout=15)

        print(f"{subject}成绩 ({exam['Name']}) 第 {page_index} 页状态码: {response.status_code}")

        if response.status_code != 200:
            print(f"{subject}成绩接口失败")
            break

        data = response.json()
        items = data.get("data", {}).get("Table", {}).get("Items", [])
        total = data.get("data", {}).get("Table", {}).get("Total", 0)

        print(f"第 {page_index} 页找到 {len(items)} 条，总计 {total} 条")

        if not items:
            break

        for item in items:
            row = {
                "考试名称": exam['Name'],
                "考号": item.get("StudentCode"),
                "姓名": item.get("StudentName"),
                "班级": item.get("ClassName"),
                f"{subject}原分": next((km.get("OriginalScoreText") for km in item.get("JiFenKmItems", []) if km.get("Km") == subject), None),
                "校内排名": item.get("SchoolRank") or item.get("TotalKmItem", {}).get("SchoolRank"),
                "班级排名": item.get("ClassRank") or item.get("TotalKmItem", {}).get("ClassRank"),
            }
            all_scores.append(row)

        page_index += 1
        sleep(3)

    return all_scores

def main():
    if not (USER_CODE and PASSWORD and SCHOOL_CODE):
        raise SystemExit("请设置 SEVEN_DAY_USER_CODE、SEVEN_DAY_PASSWORD 和 SEVEN_DAY_SCHOOL_CODE。")
    os.umask(0o077)
    session, token = login()
    if not session:
        return

    enter_school(session, token)

    # ================== 手动输入班级 ==================
    print("\n" + "="*60)
    print(f"当前年级: {GRADE}（{GRADE_LABEL}）")
    print("请输入要拉取的班级代码（多个用英文逗号分隔）")
    print(f"可直接输入接口班级标识，例如: {GRADE}21")
    print("如果在 CLASS_CODE_MAP 里配置了映射，也可输入展示名，例如: MJ2501")
    print("直接按回车 = 拉取所有班级")
    print("="*60)
    input_str = input("班级代码: ").strip()

    if input_str:
        class_codes = normalize_class_codes(input_str.split(","))
        print(f"→ 将拉取以下班级: {class_codes}")
    else:
        class_codes = []
        print("→ 将拉取所有班级")

    exams = get_exam_list(session, token)
    if not exams:
        return

    all_scores = []

    for exam in exams[:RECENT_EXAMS_COUNT]:
        rule_guid = get_rule_guid(session, token, exam)
        if rule_guid:
            print(f"\n正在处理考试: {exam['Name']}")
            for subject in SUBJECTS:
                print(f"  正在拉取 {subject} ...")
                scores = get_subject_scores(session, token, exam, subject, rule_guid, class_codes)
                all_scores.extend(scores)
        sleep(5)

    if all_scores:
        df = pd.DataFrame(all_scores)

        # 转成宽表（每行一个学生，多列考试+科目）
        pivot_df = df.pivot_table(index=["考号", "姓名", "班级"],
                                 columns="考试名称",
                                 values=[f"{s}原分" for s in SUBJECTS] + ["校内排名", "班级排名"],
                                 aggfunc='first')
        pivot_df.columns = ['_'.join(col).strip() for col in pivot_df.columns.values]
        pivot_df.reset_index(inplace=True)

        output_file = f"{GRADE_LABEL}周测六科成绩汇总_最近{RECENT_EXAMS_COUNT}次_{datetime.datetime.now().strftime('%Y%m%d')}.xlsx"
        pivot_df.to_excel(output_file, index=False, engine='openpyxl')

        print("\n" + "="*60)
        print(f"✅ 保存成功！文件名为: {output_file}")
        print("="*60)
    else:
        print("没有获取到任何成绩")

if __name__ == "__main__":
    main()
