import { useEffect, useMemo, useState } from "react";
import { SectionTitle } from "../components/SectionTitle";
import { apiDelete, apiGet, apiPatch, apiPost, apiPut } from "../lib/api";
import type { StoredProfile } from "../lib/storage";
import { availableFeatures, defaultFeatures } from "../lib/permissions";

type Props = {
  token: string | null;
  profile: StoredProfile | null;
};

type UserItem = {
  id: number;
  username: string;
  displayName: string;
  email: string;
  phone: string;
  roleType: "ADMIN" | "DIRECTOR" | "TEACHER" | "STUDENT" | "PARENT";
  studentId?: number | null;
  studentName?: string | null;
  managedClassRoomId?: number | null;
  managedClassCode?: string | null;
  managedClassName?: string | null;
  featurePermissions?: string[];
  enabled: boolean;
};

type StudentOption = {
  id: number;
  studentCode: string;
  studentName: string;
  classCode: string;
  className: string;
  parentUserId?: number | null;
};

type ClassOption = {
  id: number;
  gradeName: string;
  classCode: string;
  className: string;
};

type CreateFormState = {
  username: string;
  password: string;
  displayName: string;
  email: string;
  phone: string;
  roleType: "ADMIN" | "DIRECTOR" | "TEACHER" | "STUDENT" | "PARENT";
  studentId: string;
  managedClassRoomId: string;
  featurePermissions?: string[];
};

type EditFormState = {
  username: string;
  password: string;
  displayName: string;
  email: string;
  phone: string;
  roleType: "ADMIN" | "DIRECTOR" | "TEACHER" | "STUDENT" | "PARENT";
  studentId: string;
  managedClassRoomId: string;
  featurePermissions?: string[];
};

const INITIAL_CREATE_FORM: CreateFormState = {
  username: "",
  password: "",
  displayName: "",
  email: "",
  phone: "",
  roleType: "PARENT",
  studentId: "",
  managedClassRoomId: "",
};

const INITIAL_EDIT_FORM: EditFormState = {
  username: "",
  password: "",
  displayName: "",
  email: "",
  phone: "",
  roleType: "PARENT",
  studentId: "",
  managedClassRoomId: "",
};

export function UsersPage({ token, profile }: Props) {
  const [users, setUsers] = useState<UserItem[]>([]);
  const [students, setStudents] = useState<StudentOption[]>([]);
  const [classes, setClasses] = useState<ClassOption[]>([]);
  const [selectedClassCode, setSelectedClassCode] = useState("");
  const [editSelectedClassCode, setEditSelectedClassCode] = useState("");
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  const [form, setForm] = useState<CreateFormState>(INITIAL_CREATE_FORM);
  const [editingUserId, setEditingUserId] = useState<number | null>(null);
  const [editForm, setEditForm] = useState<EditFormState>(INITIAL_EDIT_FORM);

  async function reloadData(currentToken: string) {
    const [userRows, classRows, studentRows] = await Promise.all([
      apiGet<UserItem[]>("/users", currentToken),
      apiGet<ClassOption[]>("/users/classes", currentToken),
      apiGet<StudentOption[]>("/users/students", currentToken),
    ]);
    setUsers(userRows);
    setClasses(classRows);
    setStudents(studentRows);
  }

  useEffect(() => {
    if (!token) {
      return;
    }
    reloadData(token)
      .catch(() => {
        setUsers([]);
        setClasses([]);
        setStudents([]);
      });
  }, [token]);

  const visibleStudents = useMemo(
    () => deduplicateStudentsForBinding(
      selectedClassCode ? students.filter((student) => student.classCode === selectedClassCode) : students,
      form.studentId ? Number(form.studentId) : null
    ),
    [students, selectedClassCode, form.studentId]
  );

  const editVisibleStudents = useMemo(
    () => deduplicateStudentsForBinding(
      editSelectedClassCode ? students.filter((student) => student.classCode === editSelectedClassCode) : students,
      editForm.studentId ? Number(editForm.studentId) : null
    ),
    [students, editSelectedClassCode, editForm.studentId]
  );

  function isStudentTakenByAnotherParent(student: StudentOption, currentUserId: number | null) {
    return student.parentUserId != null && student.parentUserId !== currentUserId;
  }

function classLabel(classRoom: ClassOption) {
    return `${classRoom.gradeName} / ${classRoom.className} (${classRoom.classCode})`;
  }

  function studentLabel(student: StudentOption, currentUserId: number | null, roleType: CreateFormState["roleType"] | EditFormState["roleType"]) {
    const suffix = roleType === "PARENT" && isStudentTakenByAnotherParent(student, currentUserId) ? " / 已绑定其他家长" : "";
    return `${student.studentName} / ${student.className}${suffix}`;
  }

  function deduplicateStudentsForBinding(source: StudentOption[], selectedStudentId: number | null) {
    const grouped = new Map<string, StudentOption>();

    source.forEach((student) => {
      const key = `${student.classCode}|${student.studentName}`;
      const current = grouped.get(key);
      if (!current) {
        grouped.set(key, student);
        return;
      }

      const preferred = pickPreferredStudent(current, student, selectedStudentId);
      grouped.set(key, preferred);
    });

    return Array.from(grouped.values()).sort((left, right) => {
      const classCompare = left.className.localeCompare(right.className, "zh-CN");
      if (classCompare !== 0) {
        return classCompare;
      }
      return left.studentName.localeCompare(right.studentName, "zh-CN");
    });
  }

  function pickPreferredStudent(left: StudentOption, right: StudentOption, selectedStudentId: number | null) {
    if (selectedStudentId != null) {
      if (left.id === selectedStudentId) {
        return left;
      }
      if (right.id === selectedStudentId) {
        return right;
      }
    }

    if (left.parentUserId != null && right.parentUserId == null) {
      return left;
    }
    if (right.parentUserId != null && left.parentUserId == null) {
      return right;
    }

    return left.studentCode.localeCompare(right.studentCode, "zh-CN") <= 0 ? left : right;
  }

  function beginEdit(user: UserItem) {
    const linkedStudent = students.find((student) => student.id === user.studentId);
    setEditingUserId(user.id);
    setEditForm({
      username: user.username ?? "",
      password: "",
      displayName: user.displayName ?? "",
      email: user.email ?? "",
      phone: user.phone ?? "",
      roleType: user.roleType,
      featurePermissions: user.featurePermissions ?? defaultFeatures(user.roleType),
      studentId: user.studentId ? String(user.studentId) : "",
      managedClassRoomId: user.managedClassRoomId ? String(user.managedClassRoomId) : "",
    });
    setEditSelectedClassCode(linkedStudent?.classCode ?? "");
    setMessage("");
    setError("");
  }

  function cancelEdit() {
    setEditingUserId(null);
    setEditForm(INITIAL_EDIT_FORM);
    setEditSelectedClassCode("");
    setError("");
  }

  async function createUser() {
    if (!token) {
      return;
    }
    setMessage("");
    setError("");
    try {
      await apiPost<UserItem[]>(
        "/users",
        {
          ...form,
          studentId: form.studentId ? Number(form.studentId) : null,
          managedClassRoomId: form.managedClassRoomId ? Number(form.managedClassRoomId) : null,
        },
        token
      );
      await reloadData(token);
      setForm(INITIAL_CREATE_FORM);
      setSelectedClassCode("");
      setMessage("新用户已创建。");
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : "新增用户失败");
    }
  }

  async function saveUser() {
    if (!token || editingUserId == null) {
      return;
    }
    setMessage("");
    setError("");
    try {
      await apiPut<UserItem[]>(
        `/users/${editingUserId}`,
        {
          ...editForm,
          studentId: editForm.studentId ? Number(editForm.studentId) : null,
          managedClassRoomId: editForm.managedClassRoomId ? Number(editForm.managedClassRoomId) : null,
        },
        token
      );
      await reloadData(token);
      const updatedUser = users.find((item) => item.id === editingUserId);
      cancelEdit();
      setMessage(updatedUser ? `已更新用户 ${updatedUser.displayName}。` : "用户信息已更新。");
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : "更新用户失败");
    }
  }

  async function toggleUserEnabled(user: UserItem) {
    if (!token) {
      return;
    }
    setMessage("");
    setError("");
    try {
      await apiPatch<UserItem[]>(
        `/users/${user.id}/enabled`,
        { enabled: !user.enabled },
        token
      );
      await reloadData(token);
      setMessage(`${user.displayName} 已${user.enabled ? "禁用" : "启用"}。`);
      if (editingUserId === user.id) {
        cancelEdit();
      }
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : "更新状态失败");
    }
  }

  async function removeUser(user: UserItem) {
    if (!token) {
      return;
    }
    const confirmed = window.confirm(`确认删除用户“${user.displayName}（${user.username}）”吗？删除后无法恢复。`);
    if (!confirmed) {
      return;
    }

    setMessage("");
    setError("");
    try {
      await apiDelete<UserItem[]>(`/users/${user.id}`, token);
      await reloadData(token);
      setMessage(`已删除用户 ${user.displayName}。`);
      if (editingUserId === user.id) {
        cancelEdit();
      }
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : "删除用户失败");
    }
  }

  return (
    <div className="page-stack">
      <section className="glass section">
        <SectionTitle
          eyebrow="Users"
          title="用户与绑定关系"
          description="管理员可以新增账号、修改用户名密码，并调整老师班级、学生档案、家长绑定关系。"
        />
        {message ? <div className="glass-subtle empty-state">{message}</div> : null}
        {error ? <div className="glass-subtle empty-state">{error}</div> : null}

        <div className="smtp-editor glass-subtle">
          <label>
            用户名
            <input value={form.username} onChange={(event) => setForm({ ...form, username: event.target.value })} />
          </label>
          <label>
            密码
            <input type="password" value={form.password} onChange={(event) => setForm({ ...form, password: event.target.value })} />
          </label>
          <label>
            姓名
            <input value={form.displayName} onChange={(event) => setForm({ ...form, displayName: event.target.value })} />
          </label>
          <label>
            邮箱
            <input value={form.email} onChange={(event) => setForm({ ...form, email: event.target.value })} />
          </label>
          <label>
            手机
            <input value={form.phone} onChange={(event) => setForm({ ...form, phone: event.target.value })} />
          </label>
          <label>
            角色
            <select
              value={form.roleType}
              onChange={(event) => setForm({
                ...form,
                roleType: event.target.value as CreateFormState["roleType"],
                featurePermissions: defaultFeatures(event.target.value),
                studentId: "",
                managedClassRoomId: "",
              })}
            >
              <option value="DIRECTOR">主任</option>
              <option value="TEACHER">老师</option>
              <option value="STUDENT">学生</option>
              <option value="PARENT">家长</option>
              <option value="ADMIN">管理员</option>
            </select>
          </label>

          {form.roleType === "TEACHER" ? (
            <label>
              负责班级
              <select
                value={form.managedClassRoomId}
                onChange={(event) => setForm({ ...form, managedClassRoomId: event.target.value })}
              >
                <option value="">请选择班级</option>
                {classes.map((item) => (
                  <option key={item.id} value={item.id}>
                    {classLabel(item)}
                  </option>
                ))}
              </select>
            </label>
          ) : null}

          {form.roleType === "STUDENT" || form.roleType === "PARENT" ? (
            <>
              <label>
                班级筛选
                <select value={selectedClassCode} onChange={(event) => setSelectedClassCode(event.target.value)}>
                  <option value="">全部班级</option>
                  {classes.map((item) => (
                    <option key={item.id} value={item.classCode}>{item.className} ({item.classCode})</option>
                  ))}
                </select>
              </label>
              <label>
                绑定学生
                <select value={form.studentId} onChange={(event) => setForm({ ...form, studentId: event.target.value })}>
                  <option value="">请选择学生</option>
                  {visibleStudents.map((student) => (
                    <option
                      key={student.id}
                      value={student.id}
                      disabled={form.roleType === "PARENT" && isStudentTakenByAnotherParent(student, null)}
                    >
                      {studentLabel(student, null, form.roleType)}
                    </option>
                  ))}
                </select>
              </label>
            </>
          ) : null}

          <fieldset className="permission-picker">
            <legend>功能权限</legend>
            <small>授权仅在账号原有数据范围内生效；成绩发布和通知分别授权。</small>
            <div className="permission-grid">
              {availableFeatures(form.roleType).map((permission) => (
                <label className="permission-option" key={permission.value}>
                  <input
                    type="checkbox"
                    checked={effectiveFormPermissions(form).includes(permission.value)}
                    disabled={form.roleType === "ADMIN"}
                    onChange={() => setForm(toggleFormPermission(form, permission.value))}
                  />
                  <span>{permission.label}</span>
                </label>
              ))}
            </div>
          </fieldset>

          <small className="users-edit-note">同一个班级可绑定多位老师账号；家长仍只能绑定未被其他家长占用的学生。</small>
          <button type="button" onClick={createUser}>新增用户</button>
        </div>

        {editingUserId != null ? (
          <div className="smtp-editor glass-subtle">
            <label>
              编辑用户名
              <input
                value={editForm.username}
                onChange={(event) => setEditForm({ ...editForm, username: event.target.value })}
              />
            </label>
            <label>
              新密码
              <input
                type="password"
                value={editForm.password}
                onChange={(event) => setEditForm({ ...editForm, password: event.target.value })}
                placeholder="留空则保持原密码"
              />
            </label>
            <label>
              编辑姓名
              <input
                value={editForm.displayName}
                onChange={(event) => setEditForm({ ...editForm, displayName: event.target.value })}
              />
            </label>
            <label>
              编辑邮箱
              <input
                value={editForm.email}
                onChange={(event) => setEditForm({ ...editForm, email: event.target.value })}
              />
            </label>
            <label>
              编辑手机
              <input
                value={editForm.phone}
                onChange={(event) => setEditForm({ ...editForm, phone: event.target.value })}
              />
            </label>
            <label>
              编辑角色
              <select
                value={editForm.roleType}
                onChange={(event) => setEditForm({
                  ...editForm,
                  roleType: event.target.value as EditFormState["roleType"],
                  featurePermissions: defaultFeatures(event.target.value),
                  studentId: "",
                  managedClassRoomId: "",
                })}
              >
                <option value="DIRECTOR">主任</option>
                <option value="TEACHER">老师</option>
                <option value="STUDENT">学生</option>
                <option value="PARENT">家长</option>
                <option value="ADMIN">管理员</option>
              </select>
            </label>

            {editForm.roleType === "TEACHER" ? (
              <label>
                编辑负责班级
                <select
                  value={editForm.managedClassRoomId}
                  onChange={(event) => setEditForm({ ...editForm, managedClassRoomId: event.target.value })}
                >
                  <option value="">请选择班级</option>
                  {classes.map((item) => (
                    <option key={item.id} value={item.id}>
                      {classLabel(item)}
                    </option>
                  ))}
                </select>
              </label>
            ) : null}

            {editForm.roleType === "STUDENT" || editForm.roleType === "PARENT" ? (
              <>
                <label>
                  班级筛选
                  <select value={editSelectedClassCode} onChange={(event) => setEditSelectedClassCode(event.target.value)}>
                    <option value="">全部班级</option>
                    {classes.map((item) => (
                      <option key={item.id} value={item.classCode}>{item.className} ({item.classCode})</option>
                    ))}
                  </select>
                </label>
                <label>
                  编辑绑定学生
                  <select
                    value={editForm.studentId}
                    onChange={(event) => setEditForm({ ...editForm, studentId: event.target.value })}
                  >
                    <option value="">请选择学生</option>
                    {editVisibleStudents.map((student) => (
                      <option
                        key={student.id}
                        value={student.id}
                        disabled={editForm.roleType === "PARENT" && isStudentTakenByAnotherParent(student, editingUserId)}
                      >
                        {studentLabel(student, editingUserId, editForm.roleType)}
                      </option>
                    ))}
                  </select>
                </label>
              </>
            ) : null}

            <fieldset className="permission-picker">
              <legend>功能权限</legend>
              <small>“发布成绩”必须由管理员明确授权；管理员账号默认拥有全部功能。</small>
              <div className="permission-grid">
                {availableFeatures(editForm.roleType).map((permission) => (
                  <label className="permission-option" key={permission.value}>
                    <input
                      type="checkbox"
                      checked={effectiveFormPermissions(editForm).includes(permission.value)}
                      disabled={editForm.roleType === "ADMIN"}
                      onChange={() => setEditForm(toggleFormPermission(editForm, permission.value))}
                    />
                    <span>{permission.label}</span>
                  </label>
                ))}
              </div>
            </fieldset>

            <small className="users-edit-note">密码留空时不会修改当前用户密码。切换角色后，旧绑定会自动释放。</small>
            <div className="users-actions">
              <button type="button" onClick={saveUser}>保存修改</button>
              <button type="button" className="ghost-action" onClick={cancelEdit}>取消编辑</button>
            </div>
          </div>
        ) : null}

        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>用户名</th>
                <th>姓名</th>
                <th>角色</th>
                <th>绑定对象</th>
                <th>邮箱</th>
                <th>手机</th>
                <th>功能权限</th>
                <th>状态</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              {users.map((user) => (
                <tr key={user.id}>
                  <td>{user.username}</td>
                  <td>{user.displayName}</td>
                  <td>{user.roleType}</td>
                  <td>
                    {user.roleType === "TEACHER"
                      ? (user.managedClassName ? `${user.managedClassName} (${user.managedClassCode})` : "未绑定班级")
                      : user.roleType === "DIRECTOR"
                        ? "全年级成绩权限"
                      : user.roleType === "STUDENT" || user.roleType === "PARENT"
                        ? (user.studentName || "未绑定学生")
                        : "全局权限"}
                  </td>
                  <td>{user.email}</td>
                  <td>{user.phone}</td>
                  <td>{user.roleType === "ADMIN" ? "全部功能" : `${user.featurePermissions?.length ?? 0} 项`}</td>
                  <td>{user.enabled ? "启用" : "禁用"}</td>
                  <td>
                    <div className="users-actions">
                      <button type="button" onClick={() => beginEdit(user)}>
                        {editingUserId === user.id ? "编辑中" : "编辑"}
                      </button>
                      <button
                        type="button"
                        className="ghost-action"
                        onClick={() => toggleUserEnabled(user)}
                        disabled={profile?.username === user.username}
                        title={profile?.username === user.username ? "不能禁用当前登录账号" : undefined}
                      >
                        {user.enabled ? "禁用" : "启用"}
                      </button>
                      <button
                        type="button"
                        className="danger-action"
                        onClick={() => removeUser(user)}
                        disabled={profile?.username === user.username}
                        title={profile?.username === user.username ? "不能删除当前登录账号" : undefined}
                      >
                        删除
                      </button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
    </div>
  );
}

function effectiveFormPermissions(form: CreateFormState | EditFormState) {
  return form.roleType === "ADMIN" ? defaultFeatures("ADMIN") : form.featurePermissions ?? defaultFeatures(form.roleType);
}

function toggleFormPermission<T extends CreateFormState | EditFormState>(form: T, permission: string): T {
  const current = new Set(effectiveFormPermissions(form));
  if (current.has(permission)) {
    current.delete(permission);
  } else {
    current.add(permission);
  }
  return { ...form, featurePermissions: Array.from(current) } as T;
}
